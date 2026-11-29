"""Exercise the real environment JSON merge, shell argument, root failure and readback checks."""
from pathlib import Path
import hashlib
import subprocess
import shutil
import sys
import tempfile
import urllib.error
import urllib.request
import os
import time

ROOT = Path(__file__).resolve().parents[1]
SHA256 = '3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed'
DEPENDENCY_URLS = (
    'https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar',
    'https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar',
)


def json_dependency(jar):
    """Reuse verified bytes; retry temporary Maven errors without skipping the check."""
    if jar.exists() and hashlib.sha256(jar.read_bytes()).hexdigest() == SHA256:
        return
    jar.parent.mkdir(parents=True, exist_ok=True)
    for attempt in range(3):
        for url in DEPENDENCY_URLS:
            try:
                with urllib.request.urlopen(url, timeout=30) as response:
                    content = response.read()
            except (urllib.error.URLError, TimeoutError) as error:
                if isinstance(error, urllib.error.HTTPError) and error.code not in (408, 429, 500, 502, 503, 504):
                    raise
                last_error = error
                print(f'JSON dependency download failed (attempt {attempt + 1}): {error}', flush=True)
                continue
            if hashlib.sha256(content).hexdigest() != SHA256:
                raise RuntimeError('Unexpected JSON test dependency')
            # Replace only after verification so partial downloads never become cache hits.
            temporary = jar.with_suffix('.tmp')
            temporary.write_bytes(content)
            temporary.replace(jar)
            return
        if attempt < 2:
            time.sleep(2 ** (attempt + 1))
    raise RuntimeError('Unable to download JSON test dependency after retries') from last_error


CHECK = r'''package com.lijinmu.arashi.tools;
import org.json.*;
import java.nio.charset.StandardCharsets;
public class EnvCheck {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception {
  ZybosEnvConfig defaults=ZybosEnvConfig.parse("");
  check(defaults.environment.equals("PRODUCTION")&&!defaults.showDebugTools&&!defaults.tips);
  check(new JSONObject(defaults.json).getJSONArray("tcpServerConfigs").length()==0);
  for(String env:new String[]{"PRODUCTION","TEST","MOCK"}) {
   JSONObject source=new JSONObject(ZybosEnvConfig.DEFAULT_JSON);
   source.getJSONArray("tcpServerConfigs").put(new JSONObject().put("host","server.invalid").put("port",123));
   // This stays data even when passed through su -c, including quotes and shell substitutions.
   source.put("futureField","a'$(printf INJECTED) `printf INJECTED`;\\\"中文");
   String updated=ZybosEnvConfig.update(source.toString(),env,true,true);
   JSONObject result=new JSONObject(updated);
   check(result.getString("env").equals(env)&&result.getBoolean("isShowDebugTools")&&result.getBoolean("isTips"));
   check(result.getJSONArray("tcpServerConfigs").getJSONObject(0).getInt("port")==123);
   check(result.getString("futureField").equals(source.getString("futureField")));
   ProcessBuilder shell=new ProcessBuilder("sh","-c",
    "setprop() { printf '%s' \"$2\" > \"$ARASHI_ENV_TEST_CAPTURE\"; }; getprop() { cat \"$ARASHI_ENV_TEST_CAPTURE\"; }; "
    +ZybosEnvConfig.writeCommand(updated));
   shell.environment().put("ARASHI_ENV_TEST_CAPTURE",args[0]);
   Process process=shell.start();String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
   check(process.waitFor()==0&&output.equals(updated));
   RootShell.reply=updated;RootShell.ok=true;
   android.content.Context context=new android.content.Context();
   check(ZybosEnvController.applyConfig(context,source.toString(),env,true,true).json.equals(updated));
   check(RootShell.command.equals(ZybosEnvConfig.writeCommand(updated)));
  }
  try{ZybosEnvConfig.update(defaults.json,"UNKNOWN",false,false);throw new AssertionError();}
  catch(IllegalArgumentException expected){}
  try{ZybosEnvConfig.parse("broken");throw new AssertionError();}catch(JSONException expected){}
  android.content.Context context=new android.content.Context();
  RootShell.reply=ZybosEnvConfig.DEFAULT_JSON;RootShell.ok=true;
  check(ZybosEnvController.resetConfig(context).json.equals(ZybosEnvConfig.DEFAULT_JSON));
  check(RootShell.command.equals("setprop persist.sys.env_config '"+ZybosEnvConfig.DEFAULT_JSON+"' && getprop persist.sys.env_config"));
  ZybosEnvController.readConfig(context);check(RootShell.command.equals("getprop persist.sys.env_config"));
  check(ZybosEnvController.readFormattedProperty(context).contains("\n"));
  RootShell.reply="";check(ZybosEnvController.readFormattedProperty(context).equals("属性为空"));
  RootShell.reply="broken";check(ZybosEnvController.readFormattedProperty(context).contains("broken"));
  RootShell.ok=false;RootShell.reply="permission denied";
  try{ZybosEnvController.resetConfig(context);throw new AssertionError();}catch(IllegalStateException expected){check(expected.getMessage().contains("permission denied"));}
  RootShell.ok=true;RootShell.reply="different";
  try{ZybosEnvController.resetConfig(context);throw new AssertionError();}catch(IllegalStateException expected){check(expected.getMessage().contains("不一致"));}
  System.out.println("Zybos environment merge, shell quoting, default reset and readback checks passed");
 }
}'''
STUBS = {
 'android/content/Context.java': 'package android.content; public class Context {}',
 'com/lijinmu/arashi/tools/WorkMode.java': '''package com.lijinmu.arashi.tools;
 import android.content.Context;
 final class WorkMode {
  private final Context context;
  private WorkMode(Context context) { this.context = context; }
  static WorkMode get(Context context) { return new WorkMode(context); }
  RootShell.Result execute(Context context, String command) {
   if (this.context != context) throw new AssertionError("Context changed");
   return RootShell.run(command);
  }
 }''',
 'com/lijinmu/arashi/ui/BasePage.java': 'package com.lijinmu.arashi.ui; public class BasePage {protected void populate(){}}',
 'com/lijinmu/arashi/ui/MiuixPages.java': 'package com.lijinmu.arashi.ui; public class MiuixPages {public static void renderZybosEnvController(com.lijinmu.arashi.tools.ZybosEnvController a){}}',
 'com/lijinmu/arashi/tools/RootShell.java': '''package com.lijinmu.arashi.tools; class RootShell {
 static String reply,command;static boolean ok;static class Result{boolean ok;String output;Result(boolean b,String s){ok=b;output=s;}}
 static Result run(String s){command=s;return new Result(ok,reply);} }''',
 'com/lijinmu/arashi/tools/EnvCheck.java': CHECK,
}
with tempfile.TemporaryDirectory(prefix='arashi-env-') as directory:
    tmp=Path(directory)
    cache = Path(os.environ.get('XDG_CACHE_HOME', Path.home() / '.cache')) / 'arashi-tests'
    jar = Path(sys.argv[1]) if len(sys.argv) > 1 else cache / 'json-20240303.jar'
    json_dependency(jar)
    for name,source in STUBS.items():
        target=tmp/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(source)
    real=ROOT/'app/src/main/java/com/lijinmu/arashi/tools'
    subprocess.run([*(['javac'] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']),'-cp',str(jar),'-d',str(tmp/'classes'),*map(str,tmp.rglob('*.java')),
                    str(real/'ZybosEnvConfig.java'),str(real/'ZybosEnvController.java')],check=True)
    subprocess.run(['java','-cp',str(tmp/'classes')+':'+str(jar),'com.lijinmu.arashi.tools.EnvCheck',str(tmp/'capture')],check=True)
