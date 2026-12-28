"""Host test of the exact write script, with fake Android commands, no Root or real device."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/main/java/com/lijinmu/arashi/tools/LauncherLayoutTransaction.java"
CHECK = ROOT / "tests/LauncherLayoutTransactionCheck.java"

def fingerprint(target):
    return "\n".join(suffix + ":" + (
        hashlib.sha256(Path(str(target) + suffix).read_bytes()).hexdigest() + "  -"
        if Path(str(target) + suffix).is_file() else "absent"
    ) for suffix in ("", "-wal", "-journal"))

with tempfile.TemporaryDirectory(prefix="layout-tx-") as tmp:
    root = Path(tmp)
    classes = root / "classes"
    classes.mkdir()
    javac = [shutil.which("javac")] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
    subprocess.run(javac + ["-d", str(classes), str(SOURCE), str(CHECK)], check=True)
    fake = root / "bin"
    fake.mkdir()
    scripts = {
        "am": "exit 0",
        "ps": "printf 'NAME\\n'",
        "sync": "exit 0",
        "chcon": "exit 0",
        "ls": "if [ \"$1\" = -Zd ]; then printf 'u:object_r:app_data_file:s0 %s\\n' \"$2\"; else exec /bin/ls \"$@\"; fi",
        "mv": (
            "if [ \"$FAIL_MOVE\" = 1 ]; then for arg in \"$@\"; do case \"$arg\" in */new) "
            "/bin/mv \"$@\"; exit 7;; esac; done; fi; exec /bin/mv \"$@\""
        ),
    }
    for name, body in scripts.items():
        script = fake / name
        script.write_text("#!/bin/sh\n" + body + "\n")
        script.chmod(0o755)

    for scenario in ("success", "failed_rename_after_write", "concurrent_change"):
        directory = root / scenario
        directory.mkdir()
        target, source = directory / "launcher.db", directory / "candidate.db"
        wal = directory / "launcher.db-wal"
        shm = directory / "launcher.db-shm"
        target.write_bytes(b"original")
        wal.write_bytes(b"original wal")
        shm.write_bytes(b"original shm")
        source.write_bytes(b"candidate")
        state = fingerprint(target)
        if scenario == "concurrent_change":
            target.write_bytes(b"changed since snapshot")
        script = subprocess.check_output(["java", "-cp", str(classes),
            "com.lijinmu.arashi.tools.LauncherLayoutTransactionCheck",
            str(target), str(source), state, hashlib.sha256(source.read_bytes()).hexdigest()], text=True)
        subprocess.run(["sh", "-n"], input=script, text=True, check=True)
        env = dict(os.environ, PATH=str(fake) + ":" + os.environ["PATH"],
                   FAIL_MOVE="1" if scenario == "failed_rename_after_write" else "0")
        run = subprocess.run(["sh"], input=script, text=True, env=env, capture_output=True)
        assert not Path(str(target) + ".arashi-transaction").exists(), (scenario, run.stderr, run.stdout)
        if scenario == "success":
            assert run.returncode == 0 and target.read_bytes() == b"candidate", (run.stdout, run.stderr)
            assert not wal.exists() and not shm.exists()
        else:
            expected = b"original" if scenario == "failed_rename_after_write" else b"changed since snapshot"
            assert run.returncode != 0 and target.read_bytes() == expected, (scenario, run.stdout, run.stderr)
            assert wal.read_bytes() == b"original wal" and shm.read_bytes() == b"original shm"
    print("Launcher layout transaction checks passed")
