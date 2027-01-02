package com.lijinmu.arashi.tools;

/** Root transaction command construction; pure Java for host-side fault-injection tests. */
final class LauncherLayoutTransaction {
    private LauncherLayoutTransaction() {}
    static String quote(String s) { return "'" + s.replace("'", "'\\''") + "'"; }
    static String stop(String packageName, int userId) {
        return "am force-stop --user " + userId + " " + quote(packageName) + " >/dev/null\n"
                + "processes=$(ps -A -o NAME)\nif printf '%s\\n' \"$processes\" | awk -v p=" + quote(packageName)
                + " '$1==p || index($1,p \":\")==1 {found=1} END {exit !found}'; then "
                + "echo '桌面仍在运行，请稍后重试'; exit 1; fi\n";
    }
    static String openDatabases(String packageName) {
        return "for pid in $(ps -A -o PID,NAME | awk -v p=" + quote(packageName)
                + " '$2==p || index($2,p \":\")==1 {print $1}'); do\n"
                + "  for fd in /proc/$pid/fd/*; do\n"
                + "    path=$(readlink \"$fd\" 2>/dev/null) || continue\n"
                + "    name=${path##*/}\n"
                + "    case \"$name\" in launcher*.db|launcher*.db-wal|launcher*.db-shm|launcher*.db-journal) "
                + "if [ \"$fd\" -ef \"$d/$name\" ]; then printf '%s\\n' \"${name%%.db*}.db\"; fi ;; esac\n"
                + "  done\ndone\n";
    }
    static String fingerprint() {
        return "fingerprint() {\nfor suffix in '' -wal -journal; do\n"
                + "  f=\"$target$suffix\"; if [ -f \"$f\" ] && [ ! -L \"$f\" ]; then "
                + "printf '%s:' \"$suffix\"; sha256sum < \"$f\"; "
                + "elif [ -e \"$f\" ] || [ -L \"$f\" ]; then return 1; "
                + "else printf '%s:absent\\n' \"$suffix\"; fi\ndone\n}\n";
    }
    // Kept separate from the Root invocation so host tests can check the exact transaction script.
    static String publishCommand(String packageName, int userId, String path, String source, String state, String hash) {
        return "target=" + quote(path) + "\nsource=" + quote(source)
                + "\ntx=\"$target.arashi-transaction\"\n" + stop(packageName,userId) + fingerprint()
                + "[ \"$(fingerprint)\" = " + quote(state) + " ] || { echo '桌面数据已变化，已取消写入'; exit 1; }\n"
                + "[ ! -e \"$tx\" ] && [ ! -L \"$tx\" ]\n"
                + "mkdir -m 700 \"$tx\"\ncommitted=0\n"
                + "cleanup() {\n  code=$?; trap - EXIT HUP INT TERM; set +e; failed=0\n"
                + "  if [ \"$committed\" = 0 ] && [ ! -f \"$tx/committed\" ]; then\n"
                + "    if [ -f \"$tx/replace_started\" ]; then\n"
                + "      am force-stop --user " + userId + " " + quote(packageName) + " >/dev/null 2>&1 || failed=1\n"
                + "      if [ \"$failed\" = 0 ]; then\n"
                + "        if [ ! \"$target\" -ef \"$tx/original\" ]; then "
                + "rm -f \"$tx/restore\"; ln \"$tx/original\" \"$tx/restore\" && mv -f \"$tx/restore\" \"$target\" || failed=1; fi\n"
                + "        if [ \"$failed\" = 0 ]; then rm -f \"$target-wal\" \"$target-shm\" \"$target-journal\" || failed=1; fi\n"
                + "      fi\n    fi\n"
                + "    if [ \"$failed\" = 0 ]; then for suffix in -wal -shm -journal; do "
                + "if [ -f \"$tx/original$suffix\" ]; then rm -f \"$tx/restore$suffix\"; "
                + "ln \"$tx/original$suffix\" \"$tx/restore$suffix\" || failed=1; "
                + "if [ \"$tx/restore$suffix\" -ef \"$target$suffix\" ]; then rm -f \"$tx/restore$suffix\"; "
                + "else mv -f \"$tx/restore$suffix\" \"$target$suffix\" || failed=1; fi; fi; done; fi\n"
                + "  fi\n  if [ \"$failed\" = 0 ]; then rm -rf \"$tx\"; else echo '自动回滚未完成，请恢复中断事务'; code=1; fi\n"
                + "  exit \"$code\"\n}\ntrap cleanup EXIT\ntrap 'exit 1' HUP INT TERM\n"
                + "ln \"$target\" \"$tx/original\"\n"
                + "cp \"$source\" \"$tx/new\"\n"
                + "owner=$(stat -c '%u:%g' \"$target\"); mode=$(stat -c '%a' \"$target\"); label=$(ls -Zd \"$target\" | awk '{print $1}')\n"
                + "[ -n \"$label\" ] && [ \"$label\" != '?' ]\n"
                + "chown \"$owner\" \"$tx/new\"; chmod \"$mode\" \"$tx/new\"; chcon \"$label\" \"$tx/new\"\n"
                + "[ \"$(ls -Zd \"$tx/new\" | awk '{print $1}')\" = \"$label\" ]\n"
                + "[ \"$(sha256sum < \"$tx/new\" | awk '{print $1}')\" = " + quote(hash) + " ]\n"
                + "sync\n" + stop(packageName,userId)
                + "[ \"$(fingerprint)\" = " + quote(state) + " ] || { echo '桌面数据已变化，已取消写入'; exit 1; }\n"
                + "for suffix in -wal -shm -journal; do "
                + "if [ -e \"$target$suffix\" ]; then [ -f \"$target$suffix\" ] && [ ! -L \"$target$suffix\" ]; "
                + "mv \"$target$suffix\" \"$tx/original$suffix\"; fi; done\n"
                + "touch \"$tx/replace_started\"; sync\n"
                + "mv -f \"$tx/new\" \"$target\"\n"
                + "[ \"$(sha256sum < \"$target\" | awk '{print $1}')\" = " + quote(hash) + " ]\n"
                + "sync\ntouch \"$tx/committed\"; sync\ncommitted=1\n";
    }

}
