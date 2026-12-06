"""Verify saved freeze choice, Root fallback, commands, and hidden-app recovery."""
from pathlib import Path
import subprocess, tempfile, shutil
ROOT = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as directory:
    temp=Path(directory)
    files={
    'android/content/Context.java':'''package android.content;public class Context {
    public static final int MODE_PRIVATE=0;public String selected;
    public Prefs getSharedPreferences(String n,int m){return new Prefs();}
    public class Prefs {public String getString(String k,String d){return selected==null?d:selected;}public Editor edit(){return new Editor();}}
    public class Editor {public Editor putString(String k,String v){selected=v;return this;}public void apply(){}}}''',
    'Check.java':'''import com.lijinmu.arashi.tools.DeviceFreezeMode;import android.content.Context;
    public class Check {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
      var c=new Context();check(DeviceFreezeMode.get(c)==DeviceFreezeMode.SYSTEM);
      for(var mode:DeviceFreezeMode.values()) {
        mode.save(c);check(DeviceFreezeMode.effective(c,true)==mode);
        check(DeviceFreezeMode.effective(c,false)==(mode==DeviceFreezeMode.UNINSTALLED?mode:DeviceFreezeMode.USER));
        check(DeviceFreezeMode.get(c)==mode);check(DeviceFreezeMode.effective(c,true)==mode);
        check(mode.available(false)==(mode==DeviceFreezeMode.USER||mode==DeviceFreezeMode.UNINSTALLED));
      }
      if(args.length>0){System.out.print(DeviceFreezeMode.valueOf(args[0]).attempt(args[1],Boolean.parseBoolean(args[2])));}
    }}'''}
    for name,content in files.items():
        p=temp/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content)
    compiler=[shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
    subprocess.run([*compiler,'-d',str(temp/'classes'),*map(str,temp.rglob('*.java')),str(ROOT/'app/src/main/java/com/lijinmu/arashi/tools/DeviceFreezeMode.java')],check=True)
    def command(mode,target,freeze):
        return subprocess.check_output(['java','-cp',str(temp/'classes'),'Check',mode,target,str(freeze).lower()],text=True)
    # Simulate the vendor pm output and permission behavior; run the actual generated shell.
    for mode,verb,state in [('USER','disable-user','new state: disabled-user'),('SYSTEM','disable','new state: disabled'),('HIDDEN','hide','hidden state: true')]:
        script=command(mode,'test.pkg/.Activity',True)
        target='test.pkg' if mode=='HIDDEN' else 'test.pkg/.Activity'
        assert f"pm {verb} --user current '{target}'" in script
        pm=f"pm() {{ printf '%s\\n' '{state}'; }}\n"
        subprocess.run(['sh','-c',pm+'item_ok=0\n'+script+'\ntest "$item_ok" = 1'],check=True)
    uninstall=command('UNINSTALLED','test.pkg/.Activity',True)
    assert "pm uninstall --user 0 'test.pkg'" in uninstall
    for output,success in [('Success',True),('Failure [DELETE_FAILED_INTERNAL_ERROR]',False)]:
        pm=f"pm() {{ printf '%s\\n' '{output}'; }}\n"
        subprocess.run(['sh','-c',pm+'item_ok=0\n'+uninstall+f'\ntest "$item_ok" = {1 if success else 0}'],check=True)
    restore_uninstalled=command('UNINSTALLED','test.pkg/.Activity',False)
    for install_ok in [True,False]:
        state=temp/'installed';state.write_text('no')
        pm="""pm() {
case "$1" in
list) [ "$(cat 'STATE')" = yes ] && echo 'package:test.pkg';;
install-existing) INSTALL;;
enable) [ "$(cat 'STATE')" = yes ] && echo 'new state: enabled';;
esac
}
""".replace('STATE',str(state)).replace('INSTALL',f"echo yes > '{state}'; echo 'Package test.pkg installed for user: 0'" if install_ok else 'return 1')
        subprocess.run(['sh','-c',pm+'item_ok=0\n'+restore_uninstalled+f'\ntest "$item_ok" = {1 if install_ok else 0}'],check=True)
    restore=command('HIDDEN','test.pkg',False)
    for can_unhide,hidden,success in [(True,True,True),(False,True,False),(False,False,True)]:
        pm='''pm() {
case "$1" in
unhide) if [ CAN_UNHIDE = yes ]; then hidden=no; echo 'Package test.pkg new hidden state: false'; else return 1; fi;;
list) [ "$hidden" = yes ] || echo 'package:test.pkg';;
enable) echo 'Package test.pkg new state: enabled';;
esac
}
'''.replace('CAN_UNHIDE','yes' if can_unhide else 'no')
        # pm runs inside command substitution, so use a file for hidden state.
        state=temp/'hidden';state.write_text('yes' if hidden else 'no')
        pm=pm.replace('hidden=no;',f"echo no > '{state}';").replace('"$hidden"',f'"$(cat \'{state}\')"')
        subprocess.run(['sh','-c',pm+'item_ok=0\n'+restore+f'\ntest "$item_ok" = {1 if success else 0}'],check=True)
ui=(ROOT/'app/src/main/kotlin/com/lijinmu/arashi/ui/MiuixPages.kt').read_text()
assert 'device_freeze_automatic' not in ui and 'title = "自动选择"' not in ui
assert 'enabled = option.available(rootAvailable)' in ui
print('PASS: default disable, saved choice restoration, Root gating, hide/unhide, user uninstall/install-existing and Shell recovery')
