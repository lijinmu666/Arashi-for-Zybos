"""Check console input validation and real shell argument round-trips without root."""
import base64
import pathlib
import subprocess
import tempfile

root = pathlib.Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as tmp:
    work = pathlib.Path(tmp)
    harness = work / 'ConsoleCheck.java'
    harness.write_text(r'''
import com.lijinmu.arashi.tools.ZybosConsole;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class ConsoleCheck {
    static void emit(String value) {
        System.out.println(Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)));
    }
    static void reject(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid input accepted");
    }
    public static void main(String[] args) {
        emit(ZybosConsole.classArgument("com.example", ".MainActivity"));
        emit(ZybosConsole.classArgument("com.example", "com.other.Outer$Inner"));
        emit(ZybosConsole.installArguments(args[0], ""));
        emit(ZybosConsole.installArguments("/data/media/0/应用 更新.apk", "com.example"));
        emit(ZybosConsole.uninstallArguments("com.example"));
        reject(() -> ZybosConsole.installArguments("relative.apk", ""));
        reject(() -> ZybosConsole.installArguments("/data/media/0/", ""));
        reject(() -> ZybosConsole.installArguments("/bad\npath.apk", ""));
        reject(() -> ZybosConsole.installArguments("/bad\u0000path.apk", ""));
        reject(() -> ZybosConsole.installArguments("/app.apk", "com.example;id"));
        reject(() -> ZybosConsole.uninstallArguments(""));
        reject(() -> ZybosConsole.classArgument("com.example", ".Main;id"));
        reject(() -> ZybosConsole.classArgument("com.example", ""));
        reject(() -> ZybosConsole.classArgument("com.example;id", ".Main"));
    }
}
''')
    source = root / 'app/src/main/java/com/lijinmu/arashi/tools'
    subprocess.run(['javac', '-d', tmp, str(source / 'RootShell.java'),
                    str(source / 'ZybosConsole.java'), str(harness)], check=True)
    marker = work / 'injected'
    path = f"/data/media/0/应用 ' ; $(touch {marker}) `touch {marker}`.apk"
    lines = subprocess.check_output(['java', '-cp', tmp, 'ConsoleCheck', path], text=True).splitlines()
    expected = [
        ['s16', 'com.example.MainActivity'],
        ['s16', 'com.other.Outer$Inner'],
        ['s16', path, 'i32', '0', 's16', ''],
        ['s16', '/data/media/0/应用 更新.apk', 'i32', '0', 's16', 'com.example'],
        ['s16', 'com.example', 'i32', '0'],
    ]
    for encoded, tokens in zip(lines, expected, strict=True):
        arguments = base64.b64decode(encoded).decode()
        result = subprocess.check_output(['sh', '-c', 'set -- ' + arguments + '; printf "%s\\0" "$@"'])
        assert result.decode().split('\0')[:-1] == tokens
        assert not marker.exists(), 'Input was executed as a shell command'
print('Console validation and shell argument round-trips passed')
