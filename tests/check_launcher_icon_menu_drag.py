"""Exercise the launcher popup touch handoff with a workspace that owns the initial DOWN."""

from pathlib import Path
from shutil import which
from tempfile import TemporaryDirectory
from subprocess import run

sources = {
    "android/app/Activity.java": "package android.app; public class Activity {}",
    "android/util/Log.java": """package android.util; public class Log {
        public static void i(String tag,String text) {} public static void w(String tag,String text) {}
        public static void w(String tag,String text,Throwable error){ throw new AssertionError(text,error); }
    }""",
    "android/view/ViewParent.java": "package android.view; public interface ViewParent { ViewParent getParent(); }",
    "android/view/View.java": """package android.view;
        public class View implements ViewParent {
            public ViewParent parent;
            public Object tag;
            public ViewParent getParent(){ return parent; }
            public Object getTag(){ return tag; }
            public boolean isAttachedToWindow(){ return parent != null; }
            public Context getContext(){ return new Context(); }
            public Resources getResources(){ return new Resources(); }
            public static class Context { public String getPackageName(){ return "launcher"; } }
            public static class Resources {
                public int getIdentifier(String name,String type,String pkg){ return 1; }
                public int getDimensionPixelSize(int id){ return 12; }
            }
        }""",
    "android/view/MotionEvent.java": """package android.view;
        public class MotionEvent {
            private int action;
            private final float x,y;
            public MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}
            public static MotionEvent obtain(MotionEvent event){return new MotionEvent(event.action,event.x,event.y);}
            public void setAction(int action){this.action=action;}
            public void recycle(){}
            public static final int ACTION_DOWN=0,ACTION_MOVE=1,ACTION_UP=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=4;
            public int getActionMasked(){ return action; }
            public float getX(){ return x; }
            public float getY(){ return y; }
        }""",
    "android/view/ViewConfiguration.java": """package android.view; public class ViewConfiguration {
        public static ViewConfiguration get(View.Context context){ return new ViewConfiguration(); }
        public int getScaledTouchSlop(){ return 8; }
    }""",
    "com/lijinmu/arashi/xposed/HookConfig.java": """package com.lijinmu.arashi.xposed;
        public class HookConfig {public static final String KEY_LAUNCHER_ICON_MENU="menu"; }""",
    "com/lijinmu/arashi/xposed/ConfigManager.java": """package com.lijinmu.arashi.xposed; public class ConfigManager {
        public static boolean enabled=true;
        public static boolean isEnabledCached(String key){ return enabled; }
    }""",
    "com/lijinmu/arashi/xposed/hooks/LauncherDexFeatures.java": """package com.lijinmu.arashi.xposed.hooks;
        import java.io.IOException;
        class LauncherDexFeatures { static LauncherMaskLocator.Features find(Object ignored) throws IOException { return null; } }
    """,
    "io/github/libxposed/api/XposedModule.java": """package io.github.libxposed.api;
        import java.lang.reflect.*;
        import java.util.*;
        public class XposedModule {
            public interface Interceptor { Object call(Chain chain) throws Throwable; }
            private final Map<Method,Interceptor> hooks=new HashMap<>();
            public record Chain(Method method,Object receiver,Object[] args) {
                public Object getThisObject(){ return receiver; }
                public Object getArg(int i){ return args[i]; }
                public List<Object> getArgs(){ return Arrays.asList(args); }
                public Object proceed() throws Exception { return proceed(args); }
                public Object proceed(Object[] replacement) throws Exception { return method.invoke(receiver,replacement); }
            }
            public class Builder {
                private final Method method;
                Builder(Method method){ this.method=method; }
                public void intercept(Interceptor interceptor){ hooks.put(method,interceptor); }
            }
            public Builder hook(Method method){ return new Builder(method); }
            public Object invoke(Method method,Object receiver,Object... args) throws Throwable {
                return hooks.get(method).call(new Chain(method,receiver,args));
            }
        }""",
    "com/android/launcher3/views/BaseDragLayer.java": """package com.android.launcher3.views;
        import android.view.*;
        public class BaseDragLayer extends View {
            public boolean workspaceOwnsTouch;
            public int pageMoves,workspaceCancels;
            public boolean dispatchTouchEvent(MotionEvent event){
                switch(event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> workspaceOwnsTouch=true;
                    case MotionEvent.ACTION_MOVE -> { if(workspaceOwnsTouch) pageMoves++; }
                    case MotionEvent.ACTION_CANCEL -> { workspaceOwnsTouch=false; workspaceCancels++; }
                    case MotionEvent.ACTION_UP -> workspaceOwnsTouch=false;
                }
                return true;
            }
        }
    """,
    "com/android/launcher3/dragndrop/DragLayer.java": """package com.android.launcher3.dragndrop;
        import android.view.*;
        import com.android.launcher3.views.BaseDragLayer;
        public class DragLayer extends BaseDragLayer {
            private final Controller mDragController=new Controller();
            public Controller controller(){return mDragController;}
            public static class Controller {
                public int moves,ups,cancels;
                public boolean onControllerTouchEvent(MotionEvent event){
                    switch(event.getActionMasked()) {
                        case MotionEvent.ACTION_MOVE -> moves++;
                        case MotionEvent.ACTION_UP -> ups++;
                        case MotionEvent.ACTION_CANCEL -> cancels++;
                    }
                    return true;
                }
            }
        }
    """,
    "com/android/launcher3/popup/PopupContainerWithArrow.java": """package com.android.launcher3.popup;
        import com.android.launcher3.BubbleTextView;
        public class PopupContainerWithArrow {
            public static boolean canShow=true;
            public static int shows,closes;
            public static PopupContainerWithArrow showForIcon(BubbleTextView icon) {
                if(!canShow) return null;
                shows++;
                return new PopupContainerWithArrow();
            }
            public void close(boolean animate){ closes++; }
        }""",
    "com/lijinmu/arashi/xposed/hooks/MenuRegression.java": """package com.lijinmu.arashi.xposed.hooks;
        import android.app.Activity;
        import android.view.*;
        import com.android.launcher3.*;
        import com.android.launcher3.dragndrop.DragLayer;
        import com.android.launcher3.popup.PopupContainerWithArrow;
        import com.lijinmu.arashi.xposed.ConfigManager;
        import io.github.libxposed.api.XposedModule;
        import static android.view.MotionEvent.*;
        import java.lang.reflect.Method;

        public class MenuRegression {
            public static class Options {}
            public static class App { public int type=0; }
            static int drags;
            public static void begin(View icon,Activity activity,App item,Options options){
                if (PopupContainerWithArrow.shows > 0 && PopupContainerWithArrow.canShow
                        && ConfigManager.enabled && PopupContainerWithArrow.closes == 0) {
                    throw new AssertionError("OEM started drag while popup was open");
                }
                drags++;
            }
            static void assertCase(boolean result,String scenario){ if(!result) throw new AssertionError(scenario); }

            public static void main(String[] args) throws Throwable {
                var layer=new DragLayer();
                var workspace=new Workspace();
                workspace.parent=layer;
                var icon=new BubbleTextView();
                icon.parent=workspace;
                App item=new App();
                icon.tag=item;
                var module=new XposedModule();
                Method install=LauncherIconMenuHooks.class.getDeclaredMethod("install",XposedModule.class,
                    ClassLoader.class,LauncherMaskLocator.IconMenu.class);
                install.setAccessible(true);
                install.invoke(null,module,MenuRegression.class.getClassLoader(),new LauncherMaskLocator.IconMenu(
                    MenuRegression.class.getName(),"begin",Activity.class.getName(),App.class.getName(),"type",
                    Options.class.getName()));
                Method drag=MenuRegression.class.getMethod("begin",View.class,Activity.class,App.class,Options.class);
                Method dispatch=DragLayer.class.getMethod("dispatchTouchEvent",MotionEvent.class);
                var activity=new Activity();
                var options=new Options();

                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,9,0));
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,13,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_UP,13,0));
                assertCase(drags==0 && PopupContainerWithArrow.shows==1 && PopupContainerWithArrow.closes==0,
                    "pre-press movement and duplicate callback must not close the menu or start a drag");

                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,12,0));
                assertCase(drags==0,"threshold boundary");
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,13,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,29,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_UP,29,0));
                assertCase(drags==1 && PopupContainerWithArrow.closes==1,"resume native drag once after threshold");
                assertCase(layer.pageMoves==1,"workspace should only see the move before the long press");
                assertCase(layer.workspaceCancels==1 && !layer.workspaceOwnsTouch,"cancel the original workspace touch stream");
                assertCase(layer.controller().moves==2 && layer.controller().ups==1,
                    "controller receives threshold move, subsequent move and drop");

                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(dispatch,layer,new MotionEvent(ACTION_CANCEL,0,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,20,0));
                assertCase(drags==1 && PopupContainerWithArrow.closes==2,"cancel clears pending drag");
                assertCase(layer.controller().cancels==0,"cancel before drag stays with workspace");

                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,16,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_CANCEL,16,0));
                assertCase(layer.controller().cancels==1,"cancel after handoff reaches active native drag");

                PopupContainerWithArrow.canShow=false;
                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(dispatch,layer,new MotionEvent(ACTION_UP,0,0));
                assertCase(drags==3,"unsupported icon retains original drag");

                ConfigManager.enabled=false;
                PopupContainerWithArrow.canShow=true;
                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(drag,null,icon,activity,item,options);
                module.invoke(dispatch,layer,new MotionEvent(ACTION_UP,0,0));
                assertCase(drags==4 && PopupContainerWithArrow.shows==4,"disabled hook retains original drag");
                module.invoke(dispatch,layer,new MotionEvent(ACTION_DOWN,0,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_MOVE,25,0));
                module.invoke(dispatch,layer,new MotionEvent(ACTION_UP,25,0));
                assertCase(layer.pageMoves==2 && layer.controller().moves==3,"ordinary swipe still pages");
                System.out.println("Workspace app menu gesture regression checks passed");
            }
        }""",
}
for widget in ["Workspace", "Hotseat", "BubbleTextView"]:
    sources[f"com/android/launcher3/{widget}.java"] = f"package com.android.launcher3; public class {widget} extends android.view.View {{}}"

with TemporaryDirectory() as tmp:
    root = Path(tmp)
    for name, source in sources.items():
        file = root / name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(source)
    hooks = Path(__file__).resolve().parents[1] / "app/src/main/java/com/lijinmu/arashi/xposed/hooks"
    compiler = [which("javac")] if which("javac") else ["java", "com.sun.tools.javac.Main"]
    run([*compiler, "-d", tmp, *map(str, root.rglob("*.java")),
         str(hooks / "LauncherIconMenuHooks.java"), str(hooks / "LauncherMaskLocator.java")], check=True)
    run(["java", "-cp", tmp, "com.lijinmu.arashi.xposed.hooks.MenuRegression"], check=True)
