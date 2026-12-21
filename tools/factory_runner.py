#!/usr/bin/env python3
"""Bounded GitHub Actions workspace factory.

Input is JSON in FACTORY_TASK_SPEC:
{
  "files": [{"path": "relative/path", "content": "UTF-8 text"}],
  "checks": ["python_compile", "node_tests", "gradle_tests", "android_apk"]
}
Only predefined checks are executable. No arbitrary shell commands are accepted.
"""
from __future__ import annotations
import json
import os
import pathlib
import shutil
import subprocess
import sys
import zipfile

ROOT = pathlib.Path.cwd().resolve()
TASK_ID = os.environ.get("FACTORY_TASK_ID", "task")
if not TASK_ID or any(c not in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_." for c in TASK_ID):
    raise SystemExit("Invalid task_id")
BASE = (ROOT / "factory-work" / TASK_ID).resolve()
RESULT = (ROOT / "factory-results" / TASK_ID).resolve()
ALLOWED_CHECKS = {"python_compile", "node_tests", "gradle_tests", "android_apk"}
MAX_FILES = 500
MAX_FILE_BYTES = 2_000_000
MAX_TOTAL_BYTES = 20_000_000

def load_spec():
    raw = os.environ.get("FACTORY_TASK_SPEC", "")
    if not raw or len(raw.encode("utf-8")) > 60_000:
        raise ValueError("task_spec is missing or exceeds 60 KB")
    obj = json.loads(raw)
    if not isinstance(obj, dict):
        raise ValueError("task_spec must be a JSON object")
    return obj

def safe_path(value: str) -> pathlib.Path:
    if not isinstance(value, str) or not value or "\x00" in value:
        raise ValueError("Each file needs a valid relative path")
    candidate = pathlib.PurePosixPath(value)
    if candidate.is_absolute() or any(part in ("", ".", "..") for part in candidate.parts):
        raise ValueError(f"Unsafe file path: {value}")
    target = (BASE / pathlib.Path(*candidate.parts)).resolve()
    if BASE not in target.parents:
        raise ValueError(f"Path escapes workspace: {value}")
    return target

def prepare():
    spec = load_spec()
    files = spec.get("files", [])
    checks = spec.get("checks", [])
    if not isinstance(files, list) or len(files) > MAX_FILES:
        raise ValueError(f"files must be a list of at most {MAX_FILES} entries")
    if not isinstance(checks, list) or any(c not in ALLOWED_CHECKS for c in checks):
        raise ValueError("checks contains an unsupported operation")
    BASE.mkdir(parents=True, exist_ok=True)
    total = 0
    for item in files:
        if not isinstance(item, dict) or not isinstance(item.get("content"), str):
            raise ValueError("Each file must contain string path and content fields")
        content = item["content"].encode("utf-8")
        if len(content) > MAX_FILE_BYTES:
            raise ValueError("A file exceeds the 2 MB limit")
        total += len(content)
        if total > MAX_TOTAL_BYTES:
            raise ValueError("Workspace exceeds the 20 MB total file limit")
        target = safe_path(item.get("path"))
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
    (BASE / "factory-task.json").write_text(json.dumps({"task_id": TASK_ID, "checks": checks}, indent=2), encoding="utf-8")
    print(f"Prepared {len(files)} files in {BASE}")
    print("Requested checks: " + (", ".join(checks) if checks else "none"))

def run_check(name, command, cwd):
    print(f"\n=== CHECK: {name} ===")
    completed = subprocess.run(command, cwd=cwd, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=900)
    print(completed.stdout[-30000:])
    print(f"CHECK_EXIT_CODE={completed.returncode}")
    return completed.returncode

def execute():
    spec = load_spec()
    checks = spec.get("checks", [])
    BASE.mkdir(parents=True, exist_ok=True)
    RESULT.mkdir(parents=True, exist_ok=True)
    report = {"task_id": TASK_ID, "checks": [], "workspace": str(BASE)}
    for check in checks:
        if check == "python_compile":
            files = [str(p) for p in BASE.rglob("*.py")]
            code = run_check(check, [sys.executable, "-m", "compileall", "-q", *files], BASE) if files else 0
        elif check == "node_tests":
            if not (BASE / "package.json").exists():
                code = 2
                print("package.json not found")
            else:
                code = run_check(check, ["npm", "test", "--", "--runInBand"], BASE)
        elif check == "gradle_tests":
            gradlew = BASE / "gradlew"
            command = [str(gradlew), "test"] if gradlew.exists() else ["gradle", "test"]
            if gradlew.exists():
                gradlew.chmod(0o755)
            code = run_check(check, command, BASE)
        elif check == "android_apk":
            gradlew = BASE / "gradlew"
            if not gradlew.exists():
                code = 2
                print("Android project wrapper gradlew not found")
            else:
                gradlew.chmod(0o755)
                code = run_check(check, [str(gradlew), "assembleDebug", "testDebugUnitTest"], BASE)
                apk_dir = BASE / "app" / "build" / "outputs" / "apk"
                if apk_dir.exists():
                    dest = RESULT / "apk"
                    shutil.copytree(apk_dir, dest, dirs_exist_ok=True)
        else:
            code = 2
        report["checks"].append({"name": check, "exit_code": code, "success": code == 0})
    report["success"] = all(item["success"] for item in report["checks"])
    (RESULT / "factory-report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))
    if not report["success"]:
        raise SystemExit(1)

def package():
    RESULT.mkdir(parents=True, exist_ok=True)
    if BASE.exists():
        archive = RESULT / "workspace.zip"
        with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as zf:
            for path in BASE.rglob("*"):
                if path.is_file() and ".git" not in path.parts:
                    zf.write(path, path.relative_to(BASE))
        print(f"Packaged workspace: {archive}")
    else:
        (RESULT / "factory-report.json").write_text(json.dumps({"task_id": TASK_ID, "error": "Workspace was not prepared"}, indent=2), encoding="utf-8")

if __name__ == "__main__":
    action = sys.argv[1] if len(sys.argv) > 1 else ""
    {"prepare": prepare, "execute": execute, "package": package}.get(action, lambda: (_ for _ in ()).throw(SystemExit("Use prepare, execute, or package")))()
