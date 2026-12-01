"""Exercise actual command and settings fallback after operation failures."""
from pathlib import Path
import subprocess, tempfile, shutil
ROOT = Path(__file__).resolve().parents[1]
stubs = {
'android/content/Context.java': '''package android.content;public class Context {
public static int MODE_PRIVATE=0;public Prefs getSharedPreferences(String n,int m){return new Prefs();}
public int checkSelfPermission(String p){return android.provider.Settings.secure?0:-1;}public Object getContentResolver(){return this;}
public static class Prefs {public String getString(String k,String d){return com.lijinmu.arashi.tools.Check.mode;}public Editor edit(){return new Editor();}}
public static class Editor {public Editor putString(String k,String v){return this;}public void apply(){}}}''',
'android/content/pm/PackageManager.java':'package android.content.pm;public class PackageManager {public static int PERMISSION_GRANTED=0;}',
'android/Manifest.java':'package android;public class Manifest {public static class permission {public static String WRITE_SECURE_SETTINGS="secure";}}',
'android/os/Looper.java':'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'package android.os;public class Handler {public Handler(Looper l){}public void post(Runnable r){r.run();}}',
'androidx/activity/ComponentActivity.java':'package androidx.activity;public class ComponentActivity extends android.content.Context {public boolean isFinishing(){return false;}public boolean isDestroyed(){return false;}}',
'rikka/shizuku/Shizuku.java':'package rikka.shizuku;public class Shizuku {public static boolean pingBinder(){return true;}public static boolean isPreV11(){return false;}public static int checkSelfPermission(){return 0;}}',
'com/lijinmu/arashi/logs/RuntimeLogger.java':'package com.lijinmu.arashi.logs;public class RuntimeLogger {public static void info(String t,String s){}}',
'android/provider/Settings.java':'''package android.provider;public class Settings {
public static boolean secure,system,write=true;public static int value;
public static class System {public static boolean canWrite(Object c){return system;}public static boolean putInt(Object r,String k,int v){com.lijinmu.arashi.tools.Check.calls.add("permission");value=v;return write;}public static String getString(Object r,String k){return ""+value;}}
public static class Global {public static boolean putInt(Object r,String k,int v){return System.putInt(r,k,v);}public static String getString(Object r,String k){return System.getString(r,k);}}}''',
'com/lijinmu/arashi/tools/RootShell.java':'''package com.lijinmu.arashi.tools;class RootShell {
static class Result {boolean ok;String output;Result(boolean o,String s){ok=o;output=s;}}
static Result run(String c){Check.calls.add("root");return new Result(Check.root,"root failure");}}''',
'com/lijinmu/arashi/tools/ShizukuCommands.java':'''package com.lijinmu.arashi.tools;class ShizukuCommands {
static RootShell.Result run(Object c,String s){Check.calls.add("shell");return new RootShell.Result(Check.shell,"shell failure");}}''',
'com/lijinmu/arashi/tools/Check.java':'''package com.lijinmu.arashi.tools;
import java.util.*;import java.util.concurrent.*;import android.provider.Settings;
public class Check {
public static String mode="ROOT";public static boolean root,shell;public static List<String> calls=new ArrayList<>();
static void expect(String... s){if(!calls.equals(Arrays.asList(s)))throw new AssertionError(calls);calls.clear();}
static void check(boolean b){if(!b)throw new AssertionError();}
static void settings(boolean system,boolean success)throws Exception {
var latch=new CountDownLatch(1);var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();var ctrl=new QuickCommandController(new androidx.activity.ComponentActivity());
ctrl.writeSettingsToggle("test","test_key",system,true,(ok,out)->{try{check(ok==success);if(!ok)check(out.contains("Root"));}catch(Throwable e){failure.set(e);}finally{latch.countDown();}});
check(latch.await(5,TimeUnit.SECONDS));if(failure.get()!=null)throw new AssertionError(failure.get());}
public static void main(String[] args)throws Exception {
var context=new androidx.activity.ComponentActivity();root=true;
check(WorkMode.ROOT.execute(context,"cmd").ok);expect("root");
root=false;shell=true;check(!WorkMode.ROOT.execute(context,"cmd").ok);expect("root");
check(WorkMode.SHELL.execute(context,"cmd").ok);expect("shell");
shell=false;root=true;check(WorkMode.SHELL.execute(context,"cmd").ok);expect("shell","root");
root=false;check(!WorkMode.SHELL.execute(context,"cmd").ok);expect("shell","root");
mode="SHELL";Settings.secure=true;settings(false,true);expect("shell","root","permission");
Settings.secure=false;Settings.system=true;settings(true,true);expect("shell","root","permission");
settings(false,false);expect("shell","root");
Settings.write=false;settings(true,false);expect("shell","root","permission");
mode="ROOT";root=true;settings(true,true);expect("root");
java.lang.System.out.println("PASS: operation failure fallback, disabled Shell, settings permissions and stop on success");
}}
'''}
with tempfile.TemporaryDirectory() as directory:
    temp=Path(directory)
    for name,content in stubs.items():
        p=temp/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content)
    actual=ROOT/'app/src/main/java/com/lijinmu/arashi/tools'
    compiler=[shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
    subprocess.run([*compiler,'-d',str(temp/'classes'),*map(str,temp.rglob('*.java')),str(actual/'WorkMode.java'),str(actual/'QuickCommandController.java')],check=True)
    subprocess.run(['java','-cp',str(temp/'classes'),'com.lijinmu.arashi.tools.Check'],check=True)
