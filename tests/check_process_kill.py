"""Exercise individual scope restarts in a fake /proc tree; never touch real processes."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix="arashi-process-kill-") as directory:
    temp = Path(directory)
    source = ROOT / "app/src/main/java/com/lijinmu/arashi/tools/ScopedAppStopper.java"
    stub = temp / "RootShell.java"
    stub.write_text("""package com.lijinmu.arashi.tools;
final class RootShell {
 static boolean ok=true;static String output="ROOT_GRANTED";
 static class Result {boolean ok;String output;Result(boolean a,String b){ok=a;output=b;}}
 static Result run(String c){return new Result(ok,output);}
}""")
    context = temp / "Context.java"
    context.write_text("package android.content; public class Context {}")
    mode = temp / "WorkMode.java"
    mode.write_text("""package com.lijinmu.arashi.tools;
final class WorkMode {
 static final WorkMode INSTANCE = new WorkMode();
 static android.content.Context expected;
 static String target;
 static int executions=0;
 static WorkMode get(android.content.Context context) {
  if (context != expected) throw new AssertionError("Wrong context");
  return INSTANCE;
 }
 RootShell.Result execute(android.content.Context context, String command) {
  if (context != expected || !command.equals(ScopedAppStopper.buildCommand(target)))
   throw new AssertionError("Wrong execution request");
  executions++;
  return RootShell.run(command);
 }
}""")
    check = temp / "Check.java"
    check.write_text(r"""package com.lijinmu.arashi.tools;
public class Check {public static void main(String[] args){
 android.content.Context context = new android.content.Context();
 WorkMode.expected = context;
 WorkMode.target = args[0];
 if(!ScopedAppStopper.stop(context,args[0]).ok || WorkMode.executions!=1)throw new AssertionError();
 RootShell.ok=false;RootShell.output="ROOT_GRANTED\nAPP_KILL_FAILED";
 ScopedAppStopper.RootResult result=ScopedAppStopper.stop(context,args[0]);
 if(result.ok||!result.output.contains("APP_KILL_FAILED"))throw new AssertionError();
 for(String invalid:new String[]{null,"","com.lijinmu.arashi","com.android.captiveportallogin","com.android.settings; reboot","system_server","com.android.systemui*"}) {
  if(ScopedAppStopper.buildCommand(invalid)!=null ||
     ScopedAppStopper.stop(context,invalid).ok || WorkMode.executions!=2)throw new AssertionError();
 }
 System.out.print(ScopedAppStopper.buildCommand(args[0]));
}}""")
    compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
    subprocess.run(compiler + ["-d", str(temp), str(stub), str(context), str(mode), str(check), str(source)], check=True)

    fake = temp / "proc"
    names = {
        101: "com.android.systemui",
        102: "com.android.systemui:service",
        103: "com.android.settings",
        104: "com.android.launcher3",
        105: "com.zuoyebang.iot.pad.launcher14",
        106: "com.android.packageinstaller",
        107: "com.android.captiveportallogin",
        108: "com.zuoyebang.iot.pad.supervise",
        109: "com.zuoyebang.iot.zptcpservice",
        110: "com.android.settings:remote",
        111: "com.android.launcher3:remote",
        112: "com.zuoyebang.iot.pad.launcher14:remote",
        113: "com.android.packageinstaller:remote",
        201: "system_server",
        202: "com.android.systemui.fake",
        203: "unrelated",
        204: "com.lijinmu.arashi",
        205: "com.lijinmu.arashi:worker",
        206: "zygote",
    }
    for pid, name in names.items():
        folder = fake / str(pid)
        folder.mkdir(parents=True)
        (folder / "cmdline").write_bytes(name.encode() + b"\0ignored argument")

    # Intercept every signal and property write. No root or real /proc access.
    prelude = """id() { echo "$FAKE_UID"; }
kill() { echo "$2" >> "$KILL_LOG"; [ "$2" != "$FAIL_PID" ]; }
setprop() { echo "$*" >> "$PROP_LOG"; [ "$FAIL_PROP" = 0 ]; }
"""
    def command_for(target):
        command = subprocess.check_output(["java", "-cp", str(temp),
                "com.lijinmu.arashi.tools.Check", target], text=True)
        assert "force-stop" not in command and "am kill" not in command
        assert "com.lijinmu.arashi" not in command and "pidof" not in command
        return command.replace("/proc/", str(fake) + "/")

    def run(command, uid="0", fail="", fail_prop="0"):
        log = temp / "signals"
        prop_log = temp / "props"
        log.write_text("")
        prop_log.write_text("")
        env = dict(os.environ, FAKE_UID=uid, FAIL_PID=fail, KILL_LOG=str(log),
                   FAIL_PROP=fail_prop, PROP_LOG=str(prop_log))
        result = subprocess.run(["sh", "-c", prelude + command], env=env,
                                capture_output=True, text=True)
        return result, set(log.read_text().split()), prop_log.read_text().splitlines()

    packages = {
        "com.android.systemui": {101, 102},
        "com.android.settings": {103, 110},
        "com.android.launcher3": {104, 111},
        "com.zuoyebang.iot.pad.launcher14": {105, 112},
        "com.android.packageinstaller": {106, 113},
    }
    for package, expected in packages.items():
        command = command_for(package)
        result, killed, props = run(command)
        assert result.returncode == 0 and killed == set(map(str, expected)) and not props, package
        result, killed, props = run(command, uid="2000")
        assert result.returncode == 77 and not killed and not props and "ROOT_REQUIRED" in result.stdout
        result, killed, props = run(command, fail=str(min(expected)))
        assert result.returncode != 0 and "APP_KILL_FAILED" in result.stdout and not props

    framework = command_for("android")
    result, killed, props = run(framework)
    assert result.returncode == 0 and not killed and props == ["ctl.restart zygote"]
    result, killed, props = run(framework, uid="2000")
    assert result.returncode == 77 and not killed and not props
    result, killed, props = run(framework, fail_prop="1")
    assert result.returncode != 0 and not killed
    for folder in fake.iterdir():
        (folder / "cmdline").unlink()
        folder.rmdir()
    result, killed, props = run(command_for("com.android.settings"))
    assert result.returncode == 0 and not killed and not props

print("Individual scope restart: exact package, subprocesses, launcher isolation, root refusal, failures and framework soft reboot passed")
