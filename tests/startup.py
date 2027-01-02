"""Only for the disposable GitHub-hosted emulator started in startup.yaml."""
import os
import re
import sqlite3
import statistics
import subprocess
import tempfile
import time
from pathlib import Path

APP = "io.github.nowstart.towerbot"


def adb(*args, data=None):
    return subprocess.check_output(
        ["adb", "-s", "emulator-5554", *args], input=data, timeout=90
    ).decode().strip()


def measure(size):
    adb("shell", "am", "force-stop", APP)
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "records.db"
        db = sqlite3.connect(path)
        with db:
            db.execute("CREATE TABLE records (request_id TEXT PRIMARY KEY NOT NULL,"
                       " body TEXT NOT NULL, created INTEGER NOT NULL)")
            db.execute("PRAGMA user_version=1")
            db.executemany("INSERT INTO records VALUES(?,?,0)",
                           ((str(i), "synthetic-secret") for i in range(size)))
        db.close()
        adb("shell", "-T", f"run-as {APP} sh -c 'mkdir -p databases && cat > databases/records.db'",
            data=path.read_bytes())
    samples = []
    for _ in range(10):
        adb("logcat", "-c")
        result = adb("shell", "am", "start", "-S", "-W", "-n", APP + "/.MainActivity")
        if "Status: ok" not in result or "LaunchState: COLD" not in result:
            raise RuntimeError(result)
        samples.append(int(re.search(r"TotalTime: (\d+)", result)[1]))
        for attempt in range(30):
            time.sleep(0.2)
            log = adb("logcat", "-d", "-s", "RecordStatus:I")
            if "result=READY" in log:
                break
        print("ready", "result=READY" in log, "disk", "UI_DISK" in log, "read_error", "READ_ERROR" in log)
        if "result=READY" not in log or "synthetic-secret" in log or "UI_DISK" in log:
            raise RuntimeError("Recovery, privacy or main-thread I/O check failed")
    median = statistics.median(samples)
    print(f"{size} rows, cold starts (ms) {samples}, median {median}", flush=True)
    return median


if __name__ == "__main__":
    if os.environ.get("SYNTHETIC_RUNNER") != "github-hosted":
        raise SystemExit("Requires a disposable GitHub runner")
    for _ in range(120):
        if adb("shell", "getprop", "sys.boot_completed") == "1":
            break
        time.sleep(1)
    if adb("shell", "getprop", "ro.kernel.qemu") != "1" or adb("emu", "avd", "name").splitlines()[0] != "synthetic":
        raise SystemExit("Unexpected emulator")
    adb("install", "app/build/outputs/apk/debug/app-debug.apk")
    delta = abs(measure(0) - measure(3000))
    print(f"Absolute median difference {delta} ms")
    if delta > 500:
        raise SystemExit("Cold start budget exceeded")
