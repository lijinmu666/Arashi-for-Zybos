"""Verify shortcut badges with multiple Drawable fields, wrappers and native draw failures."""
from pathlib import Path
import shutil
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
sources = {
'android/graphics/Canvas.java':'package android.graphics;public class Canvas {}',
'android/graphics/drawable/Drawable.java':"""package android.graphics.drawable;
public abstract class Drawable {
 public interface Callback {}
 private Callback callback;
 public Callback getCallback(){return callback;}
 public void setCallback(Callback c){callback=c;}
 public abstract void draw(android.graphics.Canvas c);
}""",
'android/view/View.java':"""package android.view;
public class View implements android.graphics.drawable.Drawable.Callback {
 private Object tag;
 public Object getTag(){return tag;}
 public void setTag(Object o){tag=o;}
}""",
'android/util/Log.java':'package android.util;public class Log {public static int i(String a,String b){return 0;}public static int w(String a,String b,Throwable t){throw new AssertionError(b,t);}}',
'com/lijinmu/arashi/xposed/HookConfig.java':'package com.lijinmu.arashi.xposed;public class HookConfig {public static final String KEY_HIDE_SHORTCUT_BADGE="badge";}',
'com/lijinmu/arashi/xposed/ConfigManager.java':'package com.lijinmu.arashi.xposed;public class ConfigManager {public static boolean enabled;public static boolean isEnabledCached(String k){return enabled;}}',
'io/github/libxposed/api/XposedModule.java':"""package io.github.libxposed.api;
import java.lang.reflect.*;import java.util.*;
public class XposedModule {
 public interface Chain {Object getArg(int i);Object getThisObject();Object proceed()throws Throwable;}
 public interface Callback {Object intercept(Chain c)throws Throwable;}
 public Map<Method,Callback> callbacks=new HashMap<>();
 public class Builder {Method m;Builder(Method m){this.m=m;}public void intercept(Callback c){callbacks.put(m,c);}}
 public Builder hook(Method m){return new Builder(m);}public void deoptimize(Method m){}
}""",
'vendor/Renderer.java':"""package vendor;
import android.graphics.Canvas;import android.graphics.drawable.Drawable;
public class Renderer extends Drawable {
 public Drawable primaryBadge,policyBadge,decoration;
 public int bodyDraws;public boolean fail;
 public void nativeSlot(Drawable badge){primaryBadge=badge;}
 public void draw(Canvas c){
  bodyDraws++;
  if(primaryBadge!=null)primaryBadge.draw(c);
  if(policyBadge!=null)policyBadge.draw(c);
  if(decoration!=null)decoration.draw(c);
  if(fail)throw new IllegalStateException("native drawing failure");
 }
}""",
'com/android/launcher3/BubbleTextView.java':"""package com.android.launcher3;
public class BubbleTextView extends android.view.View {
 public vendor.Renderer icon;
 public vendor.Renderer getIcon(){return icon;}
 public void onDraw(android.graphics.Canvas c){}
}""",
'CheckBadge.java':"""import java.lang.reflect.*;
import android.graphics.*;import android.graphics.drawable.*;import com.android.launcher3.*;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;import io.github.libxposed.api.*;
public class CheckBadge {
 public static class Item {public int b;Item(int type){b=type;}}
 public static class Mark extends Drawable {int count;public void draw(Canvas c){count++;}}
 public static class Wrapper extends Drawable implements Drawable.Callback {public void draw(Canvas c){}}
 interface Body {Object run()throws Throwable;}
 static Object call(XposedModule m,Method method,Object self,Object[] args,Body body)throws Throwable {
  var hook=m.callbacks.get(method);
  if(hook==null)throw new AssertionError("missing hook "+method);
  return hook.intercept(new XposedModule.Chain(){
   public Object getArg(int i){return args[i];}public Object getThisObject(){return self;}
   public Object proceed()throws Throwable{return body.run();}
  });
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Throwable{
  XposedModule m=new XposedModule();
  LauncherShortcutBadgeHooks.hookLauncher(m,CheckBadge.class.getClassLoader());
  vendor.Renderer icon=new vendor.Renderer();
  Mark badge=new Mark(),policy=new Mark(),decoration=new Mark();
  icon.policyBadge=policy;icon.decoration=decoration;
  Method setter=vendor.Renderer.class.getMethod("nativeSlot",Drawable.class);
  call(m,setter,icon,new Object[]{badge},()->{icon.nativeSlot(badge);return null;});
  Method draw=vendor.Renderer.class.getMethod("draw",Canvas.class);
  Method viewDraw=BubbleTextView.class.getMethod("onDraw",Canvas.class);
  Canvas canvas=new Canvas();BubbleTextView view=new BubbleTextView();view.icon=icon;
  Wrapper wrapper=new Wrapper();wrapper.setCallback(view);icon.setCallback(wrapper);
  view.setTag(new Item(6));
  ConfigManager.enabled=false;
  call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;});check(badge.count==1);
  ConfigManager.enabled=true;
  call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;});
  check(badge.count==1&&policy.count==2&&decoration.count==2&&icon.primaryBadge==badge);
  for(int type:new int[]{0,2,4}){
   view.setTag(new Item(type));int before=badge.count;
   call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;});check(badge.count==before+1);
  }
  view.setTag(new Item(1));icon.setCallback(null);
  int before=badge.count;
  call(m,viewDraw,view,new Object[]{canvas},()->call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;}));
  check(badge.count==before&&icon.primaryBadge==badge);
  // Thread-local drawing context must be cleared when leaving the shortcut view.
  call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;});check(badge.count==before+1);
  icon.setCallback(wrapper);view.setTag(new Item(6));icon.fail=true;
  try{call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;});throw new AssertionError();}
  catch(IllegalStateException expected){}
  check(icon.primaryBadge==badge);
  icon.fail=false;ConfigManager.enabled=false;before=badge.count;
  call(m,draw,icon,new Object[]{canvas},()->{icon.draw(canvas);return null;});check(badge.count==before+1);
  check(icon.bodyDraws>0&&icon.policyBadge==policy&&icon.decoration==decoration);
  System.out.println("Shortcut badge slot discovery, wrapper callbacks, view context, other badges and failure restoration passed");
 }
}"""
}
sources.update({
 'android/content/Context.java':'package android.content;public class Context {}',
 'android/graphics/Rect.java':'package android.graphics;public class Rect {public Rect(){}public Rect(Rect r){}public boolean isEmpty(){return false;}}',
 'android/graphics/RectF.java':'package android.graphics;public class RectF {public RectF(Rect r){}}',
 'android/graphics/Paint.java':'package android.graphics;public class Paint {}',
 'com/lijinmu/arashi/xposed/hooks/LauncherIconHooks.java':'''package com.lijinmu.arashi.xposed.hooks;
 public class LauncherIconHooks {
 public static android.graphics.drawable.Drawable raw;
 static void bind(android.graphics.drawable.Drawable d,android.content.Context c,Object i){}
 static android.graphics.drawable.Drawable unbadgedShortcut(android.graphics.drawable.Drawable d){return raw;}
 static android.graphics.drawable.Drawable styled(android.graphics.drawable.Drawable d){return raw;}
 }''',
})
sources['android/graphics/Canvas.java']='package android.graphics;public class Canvas {public int saveLayer(RectF r,Paint p){return 1;}public void restoreToCount(int n){}}'
sources['android/graphics/drawable/Drawable.java']=sources['android/graphics/drawable/Drawable.java'].replace('public abstract void draw', 'public android.graphics.Rect getBounds(){return new android.graphics.Rect();}public void setBounds(android.graphics.Rect r){}public abstract void draw')
sources['android/view/View.java']=sources['android/view/View.java'].replace('private Object tag;', 'public android.content.Context getContext(){return new android.content.Context();}private Object tag;')
sources['com/lijinmu/arashi/xposed/HookConfig.java']=sources['com/lijinmu/arashi/xposed/HookConfig.java'].replace('KEY_HIDE_SHORTCUT_BADGE="badge";', 'KEY_HIDE_SHORTCUT_BADGE="badge",KEY_IOS_ICONS="ios";')
def run(sources,main="CheckBadge", execute=False):
    with tempfile.TemporaryDirectory(prefix='arashi-badge-') as directory:
        base=Path(directory)
        for name,source in sources.items():
            path=base/name
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text(source)
        compiler=[shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
        subprocess.run(compiler+['-d',directory,*map(str,base.rglob('*.java')),
            str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),
            str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherMaskLocator.java'),
            str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherDexFeatures.java'),
            str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherItemInfo.java'),
            str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherShortcutBadgeHooks.java')],check=True)
        if execute:
            subprocess.run(['java','-cp',directory,main],check=True)

if __name__ == "__main__":
    run(sources)
    source = (ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherShortcutBadgeHooks.java').read_text()
    assert '"g8.v"' not in source and '"b8.x"' not in source and '"d8.q"' not in source
    print("Shortcut badge hook compiles without launcher-specific renderer names")
