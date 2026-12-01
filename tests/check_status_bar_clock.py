"""Exercise the clock hook's locale, font weight, restoration and status-bar scope."""
from pathlib import Path
import ast
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
tree = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
node = next(n.value for n in tree.body if isinstance(n, ast.Assign)
            and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets))
base = ast.literal_eval(node)
stubs = {'io/github/libxposed/api/XposedModule.java': base['io/github/libxposed/api/XposedModule.java']}
stubs.update({
'android/util/Log.java': 'package android.util;public class Log {public static int i(String t,String m){return 0;}public static int w(String t,String m,Throwable e){throw new AssertionError(m,e);}}',
'android/content/res/Resources.java': '''package android.content.res;public class Resources {
 public java.util.Locale locale=java.util.Locale.SIMPLIFIED_CHINESE;
 public class Configuration {public Locales getLocales(){return new Locales();}}
 public class Locales {public java.util.Locale get(int i){return locale;}}
 public Configuration getConfiguration(){return new Configuration();}
 public String getResourceEntryName(int id){return id==1?"clock":"other";}
 public int getIdentifier(String n,String t,String p){return n.equals("battery_percentage_view")?2:0;}
 public static class NotFoundException extends RuntimeException {}}
''',
'android/graphics/Typeface.java': '''package android.graphics;public class Typeface {
 public static final int NORMAL=0;public final String family;public final int weight;public static boolean missing;public static int creations;
 public Typeface(String f,int w){family=f;weight=w;creations++;}
 public static Typeface createFromFile(String path){if(missing)throw new RuntimeException();if(!path.equals("/system/fonts/AndroidClock.ttf"))throw new AssertionError();return new Typeface("AndroidClock",400);}
 public static Typeface create(String family,int style){return new Typeface(family,400);}
 public static Typeface create(Typeface family,int weight,boolean italic){return new Typeface(family.family,weight);}
 public int getWeight(){return weight;}}
''',
'android/graphics/Paint.java': 'package android.graphics;public class Paint {public float skew;public float getTextSkewX(){return skew;}public void setTextSkewX(float s){skew=s;}public boolean bold;public boolean isFakeBoldText(){return bold;}public void setFakeBoldText(boolean b){bold=b;}}',
'android/view/ViewParent.java': 'package android.view;public interface ViewParent {ViewParent getParent();}',
'android/view/View.java': '''package android.view;public class View implements ViewParent {
 public ViewParent parent;public int id;public android.content.res.Resources resources=new android.content.res.Resources();
 public java.util.List<View> children=new java.util.ArrayList<>();
 public ViewParent getParent(){return parent;}public int getId(){return id;}
 public android.content.res.Resources getResources(){return resources;}
 public View findViewById(int i){if(id==i)return this;for(View v:children){View found=v.findViewById(i);if(found!=null)return found;}return null;}
 public void add(View v){children.add(v);v.parent=this;}}
''',
'android/widget/TextView.java': '''package android.widget;public class TextView extends android.view.View {
 public android.graphics.Typeface font=new android.graphics.Typeface("vendor",500);public android.graphics.Paint paint=new android.graphics.Paint();
 public android.graphics.Typeface getTypeface(){return font;}public void setTypeface(android.graphics.Typeface f){font=f;}
 public android.graphics.Paint getPaint(){return paint;}}
''',
'android/text/Spanned.java': 'package android.text;public interface Spanned extends CharSequence {}',
'android/text/SpannableStringBuilder.java': '''package android.text;public class SpannableStringBuilder implements Spanned {
 public final StringBuilder text;public final CharSequence source;
 public SpannableStringBuilder(CharSequence s){source=s;text=new StringBuilder(s);}
 public SpannableStringBuilder append(String s){text.append(s);return this;}
 public int length(){return text.length();}public char charAt(int i){return text.charAt(i);}
 public CharSequence subSequence(int a,int b){return text.subSequence(a,b);}public String toString(){return text.toString();}}
''',
'android/text/format/DateFormat.java': '''package android.text.format;public class DateFormat {
 public static String getBestDateTimePattern(java.util.Locale locale,String skeleton){
 if(!skeleton.equals("MMMdEEE"))throw new AssertionError(skeleton);
 return locale.getLanguage().equals("zh")?"M月d日EEE":"EEE, MMM d";}}
''',
'com/lijinmu/arashi/xposed/ConfigManager.java': 'package com.lijinmu.arashi.xposed;public class ConfigManager {public static boolean enabled;public static boolean isEnabledCached(String k){return enabled;}}',
'com/lijinmu/arashi/xposed/HookConfig.java': 'package com.lijinmu.arashi.xposed;public class HookConfig {public static final String KEY_STATUS_BAR_DATE="date";}',
'com/android/systemui/statusbar/phone/PhoneStatusBarView.java': 'package com.android.systemui.statusbar.phone;public class PhoneStatusBarView extends android.view.View {}',
'com/android/systemui/statusbar/policy/Clock.java': '''package com.android.systemui.statusbar.policy;public class Clock extends android.widget.TextView {
 public java.util.Calendar mCalendar=new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
 public CharSequence getSmallTime(){return "16:30";}}
''',
'Check.java': '''import java.util.*;import java.lang.reflect.*;import android.graphics.*;
import android.widget.*;import android.view.*;import android.text.*;
import com.android.systemui.statusbar.policy.Clock;import com.android.systemui.statusbar.phone.PhoneStatusBarView;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.StatusBarClockHooks;
import io.github.libxposed.api.XposedModule;
public class Check {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Throwable {

  var mod=new XposedModule();StatusBarClockHooks.hookSystemUI(mod,Check.class.getClassLoader());
  var method=Clock.class.getMethod("getSmallTime");
  var host=new PhoneStatusBarView();var clock=new Clock();clock.id=1;host.add(clock);
  clock.mCalendar.clear();clock.mCalendar.set(2026,Calendar.OCTOBER,17,16,30);
  var battery=new TextView();battery.id=2;battery.font=new Typeface("battery",600);host.add(battery);
  Typeface original=clock.getTypeface();clock.paint.bold=true;
  ConfigManager.enabled=false;check(mod.call(method,clock,new Object[0],()->"16:30").equals("16:30"));check(clock.font==original);
  ConfigManager.enabled=true;
  check(mod.call(method,clock,new Object[0],()->"16:30").equals("16:30  10月17日星期六"));
  check(clock.font==battery.font&&clock.font.weight==600&&!clock.paint.bold);
  int count=Typeface.creations;Typeface applied=clock.font;
  for(int i=0;i<5;i++){clock.mCalendar.add(Calendar.SECOND,1);mod.call(method,clock,new Object[0],()->"16:30");}
  check(Typeface.creations==count&&clock.font==applied);
  clock.resources.locale=Locale.US;
  check(mod.call(method,clock,new Object[0],()->"4:30 PM").equals("4:30 PM  Sat, Oct 17"));
  battery.paint.skew=-0.25f;
  battery.paint.bold=true;mod.call(method,clock,new Object[0],()->"16:30");check(clock.font==battery.font&&clock.paint.bold&&clock.paint.skew==-0.25f);
  battery.paint.bold=false;battery.font=new Typeface("battery",400);
  mod.call(method,clock,new Object[0],()->"16:30");check(clock.font.weight==400);
  var span=new SpannableStringBuilder("4:30 PM");Object result=mod.call(method,clock,new Object[0],()->span);
  check(result instanceof Spanned&&((SpannableStringBuilder)result).source==span);
  var qs=new Clock();qs.id=1;var qsHost=new View();qsHost.add(qs);Typeface qsFont=qs.font;
  check(mod.call(method,qs,new Object[0],()->"16:30").equals("16:30")&&qs.font==qsFont);
  ConfigManager.enabled=false;mod.call(method,clock,new Object[0],()->"16:30");check(clock.font==original&&clock.paint.bold);
  ConfigManager.enabled=true;mod.call(method,clock,new Object[0],()->"16:30");check(clock.font==battery.font);
  qsHost.add(clock);check(mod.call(method,clock,new Object[0],()->"16:30").equals("16:30"));check(clock.font==original&&clock.paint.bold);
  // Hidden percentage: no null failure and normal weight until the view returns.
  var hidden=new Clock();hidden.id=1;var empty=new PhoneStatusBarView();empty.add(hidden);
  mod.call(method,hidden,new Object[0],()->"16:30");check(hidden.font.family.equals("vendor"));
  var late=new TextView();late.id=2;late.font=new Typeface("battery",500);empty.add(late);
  mod.call(method,hidden,new Object[0],()->"16:30");check(hidden.font.weight==500);
  System.out.println("PASS: localized clock, battery typeface/style, font reuse, restore, spans and QS scope");
 }}''',
})
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    for name, source in stubs.items():
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
    actual = ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed'
    files = list(root.rglob('*.java')) + [actual / 'Reflect.java', actual / 'StatusBarClockFormat.java', actual / 'hooks/StatusBarClockHooks.java']
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java', 'com.sun.tools.javac.Main']
    subprocess.run([*compiler, '-d', str(root / 'classes'), *map(str, files)], check=True)
    subprocess.run(['java', '-cp', str(root / 'classes'), 'Check'], check=True)
