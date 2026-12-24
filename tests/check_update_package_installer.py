"""Exercise APK streaming, PackageInstaller commit, confirmation and failure cleanup."""
from pathlib import Path
import subprocess, tempfile, shutil
ROOT=Path(__file__).resolve().parents[1]
stubs={
'android/content/BroadcastReceiver.java':'package android.content;public abstract class BroadcastReceiver {public abstract void onReceive(Context c,Intent i);}',
'android/net/Uri.java':'package android.net;public class Uri {}',
'android/os/Looper.java':'package android.os;public class Looper {public static Looper getMainLooper(){return null;}}',
'android/os/Handler.java':'package android.os;public class Handler {public Handler(Looper l){}public void post(Runnable r){r.run();}}',
'android/widget/Toast.java':'package android.widget;public class Toast {public static final int LENGTH_LONG=1;public static String message;public static Toast makeText(Object c,String m,int l){message=m;return new Toast();}public void show(){}}',
'android/content/Context.java':'''package android.content;public class Context {
public android.content.pm.PackageManager pm=new android.content.pm.PackageManager();public ContentResolver resolver=new ContentResolver();public Intent started;
public Context getApplicationContext(){return this;}public android.content.pm.PackageManager getPackageManager(){return pm;}
public String getPackageName(){return "com.lijinmu.arashi";}public java.io.File cacheDir;public java.io.File getCacheDir(){return cacheDir;}
public ContentResolver getContentResolver(){return resolver;}public void startActivity(Intent i){started=i;}}''',
'android/content/ContentResolver.java':'''package android.content;public class ContentResolver {public boolean fail;public byte[] bytes={1,2,3,4};
public java.io.InputStream openInputStream(android.net.Uri u)throws java.io.IOException {if(fail)throw new java.io.IOException("unreadable");return new java.io.ByteArrayInputStream(bytes);}}''',
'android/content/Intent.java':'''package android.content;public class Intent {
public static final String EXTRA_INTENT="intent";public static final int FLAG_ACTIVITY_NEW_TASK=1;
public Class<?> target;public int flags;public java.util.Map<String,Object> extras=new java.util.HashMap<>();public Intent(){}public Intent(Context c,Class<?> t){target=t;}
public Intent setAction(String a){return this;}public Intent addFlags(int f){flags|=f;return this;}
public int getIntExtra(String k,int d){return extras.containsKey(k)?(Integer)extras.get(k):d;}
public String getStringExtra(String k){return (String)extras.get(k);}
@SuppressWarnings("unchecked") public <T>T getParcelableExtra(String k){return (T)extras.get(k);}}''',
'android/app/PendingIntent.java':'''package android.app;public class PendingIntent {
public static final int FLAG_UPDATE_CURRENT=1,FLAG_MUTABLE=2;public static int flags;public static android.content.Intent intent;public static boolean cancelled;
public static PendingIntent getBroadcast(android.content.Context c,int id,android.content.Intent i,int f){flags=f;intent=i;return new PendingIntent();}
public Object getIntentSender(){return this;}public void cancel(){cancelled=true;}}''',
 'android/content/pm/PackageInfo.java':'package android.content.pm;public class PackageInfo {public String packageName="com.lijinmu.arashi";public long code=422;public long getLongVersionCode(){return code;}}',
'android/content/pm/PackageManager.java':'package android.content.pm;public class PackageManager {public PackageInstaller installer=new PackageInstaller();public PackageInstaller getPackageInstaller(){return installer;}public PackageInfo archive=new PackageInfo();public PackageInfo getPackageArchiveInfo(String file,int flags){return archive;}}',
'com/lijinmu/arashi/BuildConfig.java':'package com.lijinmu.arashi;public class BuildConfig {public static final int VERSION_CODE=421;}',
'com/lijinmu/arashi/tools/OnlineUpdateChecker.java':'package com.lijinmu.arashi.tools;public class OnlineUpdateChecker { public static class UpdateInfo {public final int versionCode;public final String downloadUrl;public UpdateInfo(int code,String url){versionCode=code;downloadUrl=url;}}}',
'android/content/pm/PackageInstaller.java':'''package android.content.pm;public class PackageInstaller {
public static final String EXTRA_STATUS="status",EXTRA_STATUS_MESSAGE="message";
public static final int STATUS_FAILURE=1,STATUS_SUCCESS=0,STATUS_PENDING_USER_ACTION=-1;
public boolean abandoned,committed,failCommit;public SessionParams params;public Session session=new Session();
public static class SessionParams {public static final int MODE_FULL_INSTALL=1,USER_ACTION_REQUIRED=1;public int mode,action;public String packageName;public void setAppPackageName(String p){packageName=p;}public SessionParams(int m){mode=m;}public void setRequireUserAction(int a){action=a;}}
public int createSession(SessionParams p){params=p;return 7;}public Session openSession(int id){return session;}public void abandonSession(int id){abandoned=true;}
public class Session implements AutoCloseable {public boolean synced,outputClosed,closed;public java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
public java.io.OutputStream openWrite(String n,long o,long l){if(!n.equals("base.apk")||o!=0||l!=-1)throw new AssertionError();return new java.io.FilterOutputStream(data){public void close(){outputClosed=true;}};}
public void fsync(java.io.OutputStream o){synced=true;}
public void commit(Object sender){if(!synced||!outputClosed)throw new AssertionError();if(failCommit)throw new SecurityException("denied");committed=true;}
public void close(){closed=true;}}}''',
'Check.java':'''import com.lijinmu.arashi.tools.UpdatePackageInstaller;import android.content.*;import android.content.pm.PackageInstaller;import android.app.PendingIntent;
public class Check {static void check(boolean b){if(!b)throw new AssertionError();}
public static void main(String[] args)throws Exception {
var submit=UpdatePackageInstaller.class.getDeclaredMethod("submit",Context.class,android.net.Uri.class);submit.setAccessible(true);
for(int failure=0;failure<3;failure++) {
var context=new Context();var pi=context.pm.installer;context.resolver.fail=failure==1;pi.failCommit=failure==2;
submit.invoke(null,context,new android.net.Uri());check(pi.session.closed);
check(pi.committed==(failure==0));check(pi.abandoned==(failure!=0));
if(failure==0){check(java.util.Arrays.equals(context.resolver.bytes,pi.session.data.toByteArray()));check(pi.params.action==1);check((PendingIntent.flags&PendingIntent.FLAG_MUTABLE)!=0);check(PendingIntent.intent.target==UpdatePackageInstaller.class);}
}
var receiver=new UpdatePackageInstaller();var context=new Context();var status=new Intent();var confirm=new Intent();
status.extras.put(PackageInstaller.EXTRA_STATUS,-1);status.extras.put(Intent.EXTRA_INTENT,confirm);receiver.onReceive(context,status);check(context.started==confirm&&confirm.flags==1);
status.extras.put(PackageInstaller.EXTRA_STATUS,1);status.extras.put(PackageInstaller.EXTRA_STATUS_MESSAGE,"invalid APK");receiver.onReceive(context,status);check(android.widget.Toast.message.contains("invalid APK"));
System.out.println("PASS: selected bytes unchanged, own session, user confirmation, mutable explicit callback and failed-session cleanup");}}

''',
'OnlineCheck.java':'''import com.lijinmu.arashi.tools.*;import com.lijinmu.arashi.tools.OnlineUpdateChecker.UpdateInfo;
import android.content.Context;import java.net.*;import java.io.*;import java.nio.file.*;import java.util.*;import java.security.cert.Certificate;import javax.net.ssl.HttpsURLConnection;
public class OnlineCheck {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static byte[] body={1,2,3,4};
 static int connections;
 static class Fake extends HttpsURLConnection {
  Fake(URL u){super(u);connections++;}
  public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}
  public String getCipherSuite(){return "";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
  public int getResponseCode(){return url.getPath().equals("/redirect")||url.getPath().equals("/downgrade")?302:200;}
  public String getHeaderField(String k){return url.getPath().equals("/downgrade")?"http://example.com/apk":"/apk";}
  public String getContentType(){return url.getPath().equals("/html")?"text/html":"application/octet-stream";}
  public long getContentLengthLong(){return url.getPath().equals("/truncated")?10:url.getPath().equals("/unknown")?-1:body.length;}
  public InputStream getInputStream(){return new ByteArrayInputStream(body);}
 }
 static Context context(File dir){var c=new Context();c.cacheDir=dir;return c;}
 static void fail(Context c,String path,int code)throws Exception{
  try{OnlineUpdateInstaller.downloadAndInstall(c,new UpdateInfo(code,"https://example.com"+path),p->{});throw new AssertionError("unexpected success");}
  catch(IOException expected){check(!c.pm.installer.committed);check(c.cacheDir.list().length==0);}
 }
 public static void main(String[] args)throws Exception{
  URL.setURLStreamHandlerFactory(p->p.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL u){return new Fake(u);}}:null);
  File dir=Files.createTempDirectory("arashi-updates").toFile();
  try{
   var c=context(dir);var progress=new ArrayList<Integer>();
   OnlineUpdateInstaller.downloadAndInstall(c,new UpdateInfo(422,"https://example.com/redirect"),progress::add);
   check(connections==2);check(c.pm.installer.committed);check(Arrays.equals(body,c.pm.installer.session.data.toByteArray()));
   check(c.pm.installer.params.action==1);check(c.pm.installer.params.packageName.equals(c.getPackageName()));
   check(progress.contains(100)&&progress.get(progress.size()-1)==OnlineUpdateInstaller.PREPARING_INSTALL);check(dir.list().length==0);
   var unknown=context(dir);OnlineUpdateInstaller.downloadAndInstall(unknown,new UpdateInfo(422,"https://example.com/unknown"),p->{});check(unknown.pm.installer.committed);
   fail(context(dir),"/html",422);fail(context(dir),"/truncated",422);fail(context(dir),"/downgrade",422);fail(context(dir),"/apk",421);
   var wrongPackage=context(dir);wrongPackage.pm.archive.packageName="other.app";fail(wrongPackage,"/apk",422);
   var wrongVersion=context(dir);wrongVersion.pm.archive.code=423;fail(wrongVersion,"/apk",422);
   var invalid=context(dir);invalid.pm.archive=null;fail(invalid,"/apk",422);
   try{OnlineUpdateInstaller.downloadAndInstall(context(dir),new UpdateInfo(422,"http://example.com/apk"),p->{});throw new AssertionError();}catch(IOException expected){}
   check(dir.list().length==0);
   var failed=context(dir);failed.pm.installer.failCommit=true;
   try{OnlineUpdateInstaller.downloadAndInstall(failed,new UpdateInfo(422,"https://example.com/apk"),p->{});throw new AssertionError();}catch(SecurityException expected){check(failed.pm.installer.abandoned);}
   check(dir.list().length==0);
   System.out.println("PASS: online APK streaming, HTTPS redirects, progress, identity/version checks, failure cleanup and system confirmation");
  }finally{dir.delete();}
 }
}'''}
with tempfile.TemporaryDirectory() as directory:
    temp=Path(directory)
    for name,content in stubs.items():
        p=temp/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content)
    compiler=[shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
    subprocess.run([*compiler,'-d',str(temp/'classes'),*map(str,temp.rglob('*.java')),str(ROOT/'app/src/main/java/com/lijinmu/arashi/tools/UpdatePackageInstaller.java'),str(ROOT/'app/src/main/java/com/lijinmu/arashi/tools/OnlineUpdateInstaller.java')],check=True)
    subprocess.run(['java','-cp',str(temp/'classes'),'Check'],check=True)
    subprocess.run(['java','-cp',str(temp/'classes'),'OnlineCheck'],check=True)
