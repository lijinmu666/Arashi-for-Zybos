"""Exercise real stripped-firmware loader/session plumbing and native failure propagation."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
files = {
    'android/os/ShellCommand.java': 'package android.os; public class ShellCommand {}',
    'android/os/ParcelFileDescriptor.java': '''package android.os; public class ParcelFileDescriptor {
public static int closed;public long getStatSize(){return 128;}public void close(){closed++;}}''',
    'android/content/pm/DataLoaderParams.java': '''package android.content.pm;
public class DataLoaderParams {public boolean incremental;public DataLoaderParams(boolean i){incremental=i;}}''',
    'android/content/pm/IPackageInstallerSession.java': 'package android.content.pm;public interface IPackageInstallerSession {}',
    'android/content/pm/PackageInstaller.java': '''package android.content.pm;
import java.util.*;public class PackageInstaller {
public static class SessionParams {
 public int installFlags;public long sizeBytes=-1;public boolean isStaged,isMultiPackage;
 public DataLoaderParams dataLoaderParams;public SessionParams(int m){}
 public void setPackageSource(int source){}public void setDataLoaderParams(DataLoaderParams p){dataLoaderParams=p;}}
public static class Session {
 public static int closed;public static boolean deny;public static List<String> names=new ArrayList<>();
 public static List<byte[]> metadata=new ArrayList<>(),signatures=new ArrayList<>();
 public Session(IPackageInstallerSession s){}
 public void addFile(int location,String name,long size,byte[] meta,byte[] signature){
 if(deny)throw new SecurityException("native session rejected file");names.add(name);metadata.add(meta);signatures.add(signature);}
 public void close(){closed++;}
 public static void reset(){names.clear();metadata.clear();signatures.clear();deny=false;closed=0;}
}}''',
    'android/util/apk/V4Signature.java': '''package android.util.apk;
public class V4Signature {public static boolean invalid;
public static V4Signature readFrom(byte[] b){if(invalid)throw new IllegalArgumentException("invalid V4");return new V4Signature();}
public static V4Signature readFrom(android.os.ParcelFileDescriptor p){return readFrom(new byte[]{1});}
public byte[] toByteArray(){return new byte[]{1,2,3};}}''',
    'com/android/server/pm/PackageManagerShellCommandDataLoader.java': '''package com.android.server.pm;
import android.content.pm.*;import android.os.*;
public class PackageManagerShellCommandDataLoader {
public static boolean unavailable;
public static DataLoaderParams getIncrementalDataLoaderParams(ShellCommand shell){
 if(unavailable)throw new UnsupportedOperationException("native IncFS unavailable");return new DataLoaderParams(true);}
public static DataLoaderParams getStreamingDataLoaderParams(ShellCommand shell){return new DataLoaderParams(false);}
public static class Metadata {
 final byte mode;final String value;
 public Metadata(byte m,String v,String salt){mode=m;value=v;}
 public static Metadata forLocalFile(String p){return new Metadata((byte)1,p,"salt");}
 public byte[] toByteArray(){byte[] text=value.getBytes(java.nio.charset.StandardCharsets.UTF_8);byte[] result=new byte[text.length+1];result[0]=mode;System.arraycopy(text,0,result,1,text.length);return result;}
}}''',
    'Check.java': '''import java.io.*;import java.util.*;import android.content.pm.*;
import com.lijinmu.arashi.xposed.hooks.ShellInstallCompat;
import com.android.server.pm.PackageManagerShellCommandDataLoader;
public class Check {
static void check(boolean ok){if(!ok)throw new AssertionError();}
public static class Shell extends android.os.ShellCommand {
 String[] args;int cursor,creates,commits,abandons,writes,commitResult;boolean missing,idsig;
 SessionParamsHolder holder=new SessionParamsHolder();
 public PM mInterface=new PM();public StringWriter error=new StringWriter();
 public Shell(String...a){args=a;}
 public String getNextOption(){if(cursor==args.length)return null;String a=args[cursor];return a.startsWith("-")&&!a.equals("-")?args[cursor++]:null;}
 public String getNextArg(){return cursor<args.length?args[cursor++]:null;}
 public PrintWriter getOutPrintWriter(){return new PrintWriter(new StringWriter());}public PrintWriter getErrPrintWriter(){return new PrintWriter(error);}
 public android.os.ParcelFileDescriptor openFileForSystem(String path,String mode){return missing||path.endsWith(".idsig")&&!idsig?null:new android.os.ParcelFileDescriptor();}
 public int doCreateSession(PackageInstaller.SessionParams p,String installer,int user){creates++;holder.params=p;return 42;}
 public int doCommitSession(int id,boolean print){commits++;return commitResult;}
 public int doAbandonSession(int id,boolean print){abandons++;return 0;}
 public int doWriteSplit(int id,String path,long size,String name,boolean print){writes++;return 0;}
}
public static class SessionParamsHolder {PackageInstaller.SessionParams params;}
public static class PM {public PM getPackageInstaller(){return this;}
 public IPackageInstallerSession openSession(int id){return new IPackageInstallerSession(){};}
 public Object getSessionInfo(int id){return null;}}
static Shell run(String command,String...args){PackageInstaller.Session.reset();Shell s=new Shell(args);check(ShellInstallCompat.run(s,command)==0);return s;}
public static void main(String[] args) {
 Shell s=run("install-incremental","base.apk","split.apk");
 check(s.creates==1&&s.commits==1&&s.writes==0&&s.abandons==0&&s.holder.params.dataLoaderParams.incremental);
 check(PackageInstaller.Session.names.equals(Arrays.asList("base.apk","split.apk"))&&PackageInstaller.Session.metadata.get(0)[0]==1&&PackageInstaller.Session.closed==1);
 s=run("install-streaming","-S","128");check(!s.holder.params.dataLoaderParams.incremental&&s.writes==0&&PackageInstaller.Session.metadata.get(0)[0]==0);
 for(String version:new String[]{"0","1"}) {
  s=run("install-incremental","base.apk:128:file-id:AQID:"+version);
  check(PackageInstaller.Session.metadata.get(0)[0]==(version.equals("0")?2:3));
  check(Arrays.equals(PackageInstaller.Session.signatures.get(0),new byte[]{1,2,3}));
 }
 for(String[] bad:new String[][]{{"-"},{"base.apk:0"},{"base.apk:128:x:AQID:2"},{"base.apk:128:x:!"},{"base.apk:128","base.apk:128"},{"-S","128","-","b.apk"}}) {
  s=new Shell(bad);check(ShellInstallCompat.run(s,"install-incremental")==1&&s.creates==0&&!s.error.toString().isEmpty());
 }
 android.util.apk.V4Signature.invalid=true;s=new Shell("base.apk:128:x:AQID:1");
 check(ShellInstallCompat.run(s,"install-incremental")==1&&s.creates==0);android.util.apk.V4Signature.invalid=false;
 PackageManagerShellCommandDataLoader.unavailable=true;s=new Shell("base.apk");
 check(ShellInstallCompat.run(s,"install-incremental")==1&&s.creates==0&&s.error.toString().contains("IncFS"));PackageManagerShellCommandDataLoader.unavailable=false;
 s=new Shell("base.apk");s.commitResult=7;check(ShellInstallCompat.run(s,"install-incremental")==7&&s.abandons==1&&s.commits==1);
 PackageInstaller.Session.reset();PackageInstaller.Session.deny=true;s=new Shell("base.apk");
 check(ShellInstallCompat.run(s,"install-incremental")==1&&s.commits==0&&s.abandons==1&&PackageInstaller.Session.closed==1&&s.error.toString().contains("native session rejected"));
 PackageInstaller.Session.reset();s=new Shell("base.apk");s.idsig=true;
 check(ShellInstallCompat.run(s,"install-incremental")==0&&Arrays.equals(PackageInstaller.Session.signatures.get(0),new byte[]{1,2,3}));
 System.out.println("PASS: real loader selection, APK/splits/stdin/V4, native rejection, cleanup and unchanged commit result");
}}''',
}
with tempfile.TemporaryDirectory() as directory:
    base = Path(directory)
    for name, content in files.items():
        path = base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    sources = list(base.rglob('*.java')) + [ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks' / name
                                          for name in ('ShellInstallCompat.java', 'ShellDataLoaderCompat.java')]
    subprocess.run(['javac', '--release', '8', '-d', str(base / 'classes'), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', str(base / 'classes'), 'Check'], check=True)
