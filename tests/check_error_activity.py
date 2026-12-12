"""Run the actual component commands against simulated launcher/permission states."""
from pathlib import Path
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as directory:
    temp = Path(directory)
    harness = temp / 'Check.java'
    harness.write_text('''import com.lijinmu.arashi.tools.LauncherErrorActivityCommands;
public class Check { public static void main(String[] args) {
System.out.print(LauncherErrorActivityCommands.command(Boolean.parseBoolean(args[0])));
}}''')
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java', 'com.sun.tools.javac.Main']
    subprocess.run([*compiler, '-d', directory, str(harness), str(root / 'app/src/main/java/com/lijinmu/arashi/tools/LauncherErrorActivityCommands.java')], check=True)
    for enabled in [False, True]:
        command = subprocess.check_output(['java', '-cp', directory, 'Check', str(enabled).lower()], text=True)
        for uid, launcher, success in [('0', 'com.android.launcher3', True), ('0', 'com.zuoyebang.iot.pad.launcher14', True), ('0', 'missing', False), ('2000', 'com.android.launcher3', False)]:
            verb, state = ('enable', 'enabled') if enabled else ('disable', 'disabled')
            shell = f'''id() {{ echo {uid}; }}
pm() {{
    [ "$1" = '{verb}' ] && [ "$2" = '--user' ] && [ "$3" = current ] || exit 42
    [ "$4" = '{launcher}/com.zuoyebang.iot.pad.launcher.ErrorActivity' ] || return 1
    echo 'new state: {state}'
}}
'''
            result = subprocess.run(['sh', '-c', shell + command], capture_output=True, text=True)
            assert (result.returncode == 0) == success, result.stdout + result.stderr

ui = (root / 'app/src/main/kotlin/com/lijinmu/arashi/ui/DeviceControlPage.kt').read_text()
targets = ui.split('private val deviceControlComponents = mapOf(', 1)[1].split('@Suppress', 1)[0]
assert 'ErrorActivity' not in targets
print('PASS: dedicated ErrorActivity entry, component disable/enable, launcher variants and Root gating')
