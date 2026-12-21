"""P20's bitmap badge replacement must preserve vendor drawable overlays."""
from pathlib import Path
import runpy
fixture=runpy.run_path(str(Path(__file__).with_name('check_launcher_shortcut_badge.py')),run_name='fixture')
sources=fixture['sources'].copy()
sources['android/util/Log.java']='package android.util;public class Log {public static void i(String t,String m){}public static void w(String t,String m,Throwable e){}}'
sources.pop('CheckBadge.java')
sources['com/android/launcher3/BubbleTextView.java']='''package com.android.launcher3;public class BubbleTextView extends android.view.View {public d8.q icon;public d8.q getIcon(){return icon;}public void onDraw(android.graphics.Canvas c){}}'''
sources['d8/q.java']='''package d8;import android.graphics.*;import android.graphics.drawable.*;
public class q extends Drawable {public Paint a=new Paint();public Drawable o,p;public int nativeCalls;
public void a(Canvas c,Rect r){nativeCalls++;}public void draw(Canvas c){a(c,getBounds());if(o!=null)o.draw(c);if(p!=null)p.draw(c);}}
'''
sources['CheckP20.java']='''import java.lang.reflect.*;import android.graphics.*;import android.graphics.drawable.*;import com.android.launcher3.*;import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;import io.github.libxposed.api.*;
public class CheckP20 {
 public static class Item {public int b=6;}
 public static class Mark extends Drawable {public int draws;public boolean fail;public void draw(Canvas c){draws++;if(fail)throw new IllegalStateException();}}
 interface Body {Object run()throws Throwable;}
 static Object call(XposedModule m,Method method,Object self,Object[] args,Body body)throws Throwable {
 return m.callbacks.get(method).intercept(new XposedModule.Chain(){public Object getArg(int i){return args[i];}public Object getThisObject(){return self;}public Object proceed()throws Throwable{return body.run();}});}
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Throwable {
 var m=new XposedModule();LauncherShortcutBadgeHooks.hookLauncher(m,CheckP20.class.getClassLoader());
 var icon=new d8.q();var view=new BubbleTextView();view.icon=icon;view.setTag(new Item());icon.setCallback(view);
 var overlay=new Mark();var secondOverlay=new Mark();icon.o=overlay;icon.p=secondOverlay;
 var raw=new Mark();LauncherIconHooks.raw=raw;
 Method body=d8.q.class.getMethod("a",Canvas.class,Rect.class);Canvas c=new Canvas();Object[] values={c,new Rect()};
 ConfigManager.enabled=true;call(m,body,icon,values,()->{icon.nativeCalls++;return null;});
 check(raw.draws==1&&icon.nativeCalls==0&&icon.o==overlay&&icon.p==secondOverlay);
 ConfigManager.enabled=false;call(m,body,icon,values,()->{icon.nativeCalls++;return null;});check(icon.nativeCalls==1);
 ConfigManager.enabled=true;LauncherIconHooks.raw=null;
 call(m,body,icon,values,()->{icon.nativeCalls++;return null;});check(icon.nativeCalls==2);
 LauncherIconHooks.raw=raw;view.setTag(new Object());call(m,body,icon,values,()->{icon.nativeCalls++;return null;});check(raw.draws==1&&icon.nativeCalls==3);
 view.setTag(new Item());raw.fail=true;
 try{call(m,body,icon,values,()->null);throw new AssertionError();}catch(IllegalStateException expected){}
 check(icon.o==overlay&&icon.p==secondOverlay);
 System.out.println("P20 raw shortcut replacement, missing-artwork/native fallback, off switch and policy overlays passed");
 }}'''
fixture['run'](sources,'CheckP20')
source = (Path(__file__).resolve().parents[1] /
        'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherShortcutBadgeHooks.java').read_text()
assert '"d8.q"' not in source
print("P20 badge hook compiles without a P20 renderer name")
