package com.lijinmu.arashi.tools;

import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Process;
import android.os.UserManager;
import android.provider.Settings;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.lijinmu.arashi.tools.LauncherLayoutPlanner.*;
import static com.lijinmu.arashi.tools.LauncherLayoutTransaction.quote;
import static com.lijinmu.arashi.tools.LauncherLayoutTransaction.fingerprint;

/** Root-only, offline SQLite layout editing for the sampled AIbangOS Launcher3 variants. */
public final class LauncherLayoutTool {
    private static final String A12 = "com.android.launcher3";
    private static final String A14 = "com.zuoyebang.iot.pad.launcher14";
    private static final Pattern DB_NAME = Pattern.compile("launcher(?:_pre_k12|_[1-9][0-9]?_by_[1-9][0-9]?)?\\.db");
    private static final Pattern GRID_NAME = Pattern.compile("launcher_([0-9]+)_by_([0-9]+)\\.db");
    private static final String[] COLUMNS = {"_id","itemType","profileId","container","screen",
            "cellX","cellY","spanX","spanY","rank","title","intent"};
    private static final Object LOCK = new Object();

    private LauncherLayoutTool() {}

    public record Target(String packageName, String versionName, long versionCode, int userId,
                         String dataDir, List<String> databases, Set<String> openDatabases,
                         boolean globalMountNamespace) {
        public String suggestedDatabase() {
            if (openDatabases.size() == 1) return openDatabases.iterator().next();
            return databases.size() == 1 ? databases.get(0) : "";
        }
    }
    public record Result(int changed, int skipped, String message) {}
    private record GridInfo(Grid grid, boolean confirmed) {}


    private static String checked(String command) throws IOException {
        return checked(false, command);
    }
    private static String checked(boolean globalMountNamespace, String command) throws IOException {
        String script = "set -e\n[ \"$(id -u)\" = 0 ] || { echo '需要 Root 权限'; exit 1; }\n" + command;
        RootShell.Result result = globalMountNamespace ? RootShell.runInGlobalMountNamespace(script) : RootShell.run(script);
        if (!result.ok) throw new IOException(result.output.trim());
        return result.output.trim();
    }
    private static String dbPath(Target target, String database) {
        if (!DB_NAME.matcher(database).matches() || !target.databases.contains(database))
            throw new IllegalArgumentException("无效的桌面布局数据库");
        return target.dataDir + "/databases/" + database;
    }

    /** Resolve the actual HOME handler when both packages exist; do not modify an arbitrary app. */
    public static Target detect(Context context) throws Exception {
        synchronized (LOCK) {
            return detectInternal(context);
        }
    }
    private static Target detectInternal(Context context) throws Exception {
        String currentUser = checked("am get-current-user");
        int user = Integer.parseInt(currentUser);
        if (user != Process.myUid() / 100000) throw new IOException("只支持当前运行 Arashi 的用户");
        PackageManager pm = context.getPackageManager();
        List<PackageInfo> candidates = new ArrayList<>();
        for (String pkg : List.of(A12, A14)) {
            try { candidates.add(pm.getPackageInfo(pkg, 0)); }
            catch (PackageManager.NameNotFoundException ignored) {}
        }
        if (candidates.isEmpty()) throw new IOException("没有找到作业帮桌面");
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        String active = resolved == null || resolved.activityInfo == null ? "" : resolved.activityInfo.packageName;
        PackageInfo selected = null;
        for (PackageInfo candidate : candidates) if (candidate.packageName.equals(active)) selected = candidate;
        if (selected == null && candidates.size() == 1) selected = candidates.get(0);
        if (selected == null) throw new IOException("同时存在两个作业帮桌面，无法确认正在使用的包名");
        String pkg = selected.packageName;
        String dataDir = selected.applicationInfo.dataDir;
        if (!dataDir.equals("/data/user/" + user + "/" + pkg)
                && !(user == 0 && dataDir.equals("/data/data/" + pkg)))
            throw new IOException("桌面数据目录异常");
        String dir = dataDir + "/databases";
        String probe = "d=" + quote(dir) + "\n"
                // On newer Android releases /data/user/.../databases may be a symlink into
                // data_mirror. Validate the resolved path instead of rejecting that layout.
                + "[ -d \"$d\" ] || { echo '当前 Root 进程无法看到桌面数据目录'; ls -ld \"$d\"; exit 1; }\n"
                + "canonical=$(readlink -f \"$d\")\n"
                + "case \"$canonical\" in "
                + quote("/data/user/" + user + "/" + pkg + "/databases")
                + "|" + quote("/data_mirror/data_ce/null/" + user + "/" + pkg + "/databases")
                + "|" + quote("/data_mirror/data_ce/" + user + "/" + pkg + "/databases")
                + (user == 0 ? "|" + quote("/data/data/" + pkg + "/databases") : "") + ") ;; "
                + "*) echo '桌面数据目录异常'; exit 1;; esac\n"
                + "for f in \"$d\"/launcher*.db; do [ -f \"$f\" ] && [ ! -L \"$f\" ] && basename \"$f\" || :; done\n"
                + "echo --OPEN--\n" + LauncherLayoutTransaction.openDatabases(pkg);
        String output;
        boolean globalMountNamespace = false;
        try {
            output = checked(probe);
        } catch (IOException appNamespaceFailure) {
            // App-launched Root can inherit a restricted view of /data/user. Select
            // the working namespace with a read-only probe before any DB operation.
            try {
                output = checked(true, probe);
                globalMountNamespace = true;
            } catch (IOException globalNamespaceFailure) {
                throw new IOException("桌面数据库检测失败：" + dir
                        + "\n普通 Root：" + appNamespaceFailure.getMessage()
                        + "\n全局挂载 Root：" + globalNamespaceFailure.getMessage(), globalNamespaceFailure);
            }
        }
        List<String> available = new ArrayList<>();
        Set<String> opened = new HashSet<>();
        boolean open = false;
        for (String line : output.split("\\R")) {
            if (line.equals("--OPEN--")) { open = true; continue; }
            String name = line;
            if (!DB_NAME.matcher(name).matches()) continue;
            if (!open && !available.contains(name)) available.add(name);
            if (open) opened.add(name);
        }
        Collections.sort(available);
        opened.retainAll(available);
        if (available.isEmpty()) throw new IOException("没有找到可识别的布局数据库，请先打开一次桌面");
        return new Target(pkg, selected.versionName, selected.getLongVersionCode(), user, dataDir,
                Collections.unmodifiableList(available), Collections.unmodifiableSet(opened), globalMountNamespace);
    }

    private static Target recheck(Context context, Target expected, String database) throws Exception {
        Target current = detectInternal(context);
        if (!current.packageName.equals(expected.packageName) || current.versionCode != expected.versionCode
                || current.userId != expected.userId || !current.dataDir.equals(expected.dataDir))
            throw new IOException("桌面或用户已变化，请重新检测");
        dbPath(current, database);
        return current;
    }

    private static String stop(Target t) { return LauncherLayoutTransaction.stop(t.packageName,t.userId); }
    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) digest.update(buf, 0, n);
        }
        return hex(digest.digest());
    }
    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format(Locale.ROOT, "%02x", b & 255));
        return s.toString();
    }
    private static String deviceKey(Context context) throws Exception {
        String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.trim().isEmpty()) throw new IOException("无法确认当前设备身份");
        return hex(MessageDigest.getInstance("SHA-256").digest(
                ("arashi-launcher-layout-v1:" + androidId).getBytes(StandardCharsets.UTF_8)));
    }
    private static long profile(Context c) throws IOException {
        UserManager manager = c.getSystemService(UserManager.class);
        long serial = manager == null ? -1 : manager.getSerialNumberForUser(Process.myUserHandle());
        if (serial < 0) throw new IOException("无法确定当前桌面用户");
        return serial;
    }

    private static final class Session implements AutoCloseable {
        final Context context;
        final Target target;
        final String name, path;
        final File directory, copy;
        final String state;
        Session(Context context, Target target, String name) throws Exception {
            this(context,target,name,true);
        }
        Session(Context context, Target target, String name, boolean stopLauncher) throws Exception {
            this.context = context; this.target = target; this.name = name; path = dbPath(target, name);
            directory = Files.createTempDirectory(context.getCacheDir().toPath(), "launcher-layout-").toFile();
            copy = new File(directory, "layout.db");
            try {
                // Writes snapshot a stopped launcher. Reload verification only reads a stable copy.
                state = checked(target.globalMountNamespace, "target=" + quote(path) + "\n"
                        + "tx=\"$target.arashi-transaction\"\n"
                        + "[ ! -e \"$tx\" ] || { echo '存在中断的桌面写入，请先恢复中断事务'; exit 1; }\n"
                        + (stopLauncher ? stop(target) : "") + fingerprint()
                        + "[ -f \"$target\" ] && [ ! -L \"$target\" ]\n"
                        + "before=$(fingerprint)\n"
                        + "worklabel=$(ls -Zd " + quote(directory.getAbsolutePath()) + " | awk '{print $1}')\n"
                        + "[ -n \"$worklabel\" ] && [ \"$worklabel\" != '?' ]\n"
                        + "for suffix in '' -wal -journal; do "
                        + "if [ -f \"$target$suffix\" ]; then cp \"$target$suffix\" "
                        + quote(copy.getAbsolutePath()) + "\"$suffix\"; chmod 600 "
                        + quote(copy.getAbsolutePath()) + "\"$suffix\"; chown " + Process.myUid() + ":" + Process.myUid()
                        + " " + quote(copy.getAbsolutePath()) + "\"$suffix\"; chcon \"$worklabel\" "
                        + quote(copy.getAbsolutePath()) + "\"$suffix\"; fi; done\n"
                        + "[ \"$before\" = \"$(fingerprint)\" ] || { echo '桌面数据发生变化，请重试'; exit 1; }\n"
                        + "printf '%s\\n' \"$before\"");
                if (!copy.isFile() || copy.length() == 0) throw new IOException("无法读取桌面数据库");
            } catch (Exception ex) { close(); throw ex; }
        }
        SQLiteDatabase open() {
            return SQLiteDatabase.openDatabase(copy.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
        }
        @Override public void close() {
            File[] files = directory.listFiles();
            if (files != null) for (File file : files) file.delete();
            directory.delete();
        }
    }

    private static Set<String> columns(SQLiteDatabase db, String table) {
        Set<String> result = new HashSet<>();
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            int name = c.getColumnIndexOrThrow("name");
            while (c.moveToNext()) result.add(c.getString(name));
        }
        return result;
    }
    private static void requireSchema(SQLiteDatabase db) throws IOException {
        if (!columns(db, "favorites").containsAll(Arrays.asList(COLUMNS)))
            throw new IOException("桌面数据库格式不受支持");
    }
    private static void checkIntegrity(SQLiteDatabase db) throws IOException {
        try (Cursor c = db.rawQuery("PRAGMA integrity_check(1)", null)) {
            if (!c.moveToFirst() || !"ok".equalsIgnoreCase(c.getString(0)))
                throw new IOException("桌面数据库完整性校验失败");
        }
    }
    private static void consolidate(SQLiteDatabase db) throws IOException {
        try (Cursor c = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
            if (c.moveToFirst() && c.getInt(0) != 0) throw new IOException("数据库日志尚未合并");
        }
        try (Cursor c = db.rawQuery("PRAGMA journal_mode=DELETE", null)) {
            if (!c.moveToFirst() || !"delete".equalsIgnoreCase(c.getString(0)))
                throw new IOException("无法清理数据库日志");
        }
        checkIntegrity(db);
    }

    private static ComponentName ordinaryComponent(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            // Launcher3 persists intents with toUri(0), including those without a URI scheme.
            Intent intent = Intent.parseUri(raw, 0);
            ComponentName component = intent.getComponent();
            if (component == null || !Intent.ACTION_MAIN.equals(intent.getAction())
                    || !intent.hasCategory(Intent.CATEGORY_LAUNCHER) || intent.getData() != null
                    || intent.getSelector() != null || intent.hasExtra("fake_icon")
                    || component.getPackageName().equals(A12) || component.getPackageName().equals(A14))
                return null;
            return component;
        } catch (java.net.URISyntaxException ignored) { return null; }
    }

    private static Intent ordinaryApp(Context context, ComponentName component) {
        if (component == null || component.getPackageName().startsWith("com.zuoyebang.")) return null;
        try {
            Intent canonical = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            // Query the actual public LAUNCHER entry rather than trusting a component from JSON.
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(component.getPackageName());
            for (ResolveInfo info : context.getPackageManager().queryIntentActivities(query, 0))
                if (info.activityInfo != null && info.activityInfo.exported
                        && info.activityInfo.name.equals(component.getClassName())) return canonical;
        } catch (Exception ignored) {}
        return null;
    }
    private static boolean ordinaryExistingShortcut(Context context, String raw) {
        try {
            Intent intent = Intent.parseUri(raw, 0);
            ComponentName component = intent.getComponent();
            if (component == null || intent.hasExtra("fake_icon") || intent.getSelector() != null)
                return false;
            String pkg = component.getPackageName();
            if (pkg.equals(A12) || pkg.equals(A14) || pkg.startsWith("com.zuoyebang.")) return false;
            // This only moves an existing row; it never starts or recreates a shortcut.
            context.getPackageManager().getPackageInfo(pkg,0);
            return true;
        } catch (Exception ignored) { return false; }
    }
    private static List<Item> readRows(Context context, SQLiteDatabase db, long profile) throws IOException {
        requireSchema(db);
        List<Item> rows = new ArrayList<>();
        Map<String, Boolean> launchable = new HashMap<>();
        try (Cursor c = db.query("favorites", COLUMNS, null, null, null, null, "_id")) {
            while (c.moveToNext()) {
                if (rows.size() >= MAX_ITEMS) throw new IOException("桌面项目数量超出安全范围");
                long id = c.getLong(0), user = c.isNull(2) ? -1 : c.getLong(2);
                int type = Math.toIntExact(c.getLong(1));
                String title = c.isNull(10) ? "" : c.getString(10), intent = c.isNull(11) ? "" : c.getString(11);
                if (c.getLong(3) == DESKTOP)
                    for (int i = 4; i <= 8; i++) if (c.isNull(i)) throw new IOException("桌面坐标为空");
                boolean movable = false;
                if (user == profile && type == 2) movable = true;
                else if (user == profile && type == 0) movable = launchable.computeIfAbsent(intent, raw -> {
                    ComponentName component = ordinaryComponent(raw);
                    return component != null && !component.getPackageName().startsWith("com.zuoyebang.");
                });
                else if (user == profile && (type == 1 || type == 6))
                    movable = ordinaryExistingShortcut(context,intent);
                rows.add(new Item(id, type, user, c.getLong(3), c.getLong(4), Math.toIntExact(c.getLong(5)), Math.toIntExact(c.getLong(6)),
                        Math.toIntExact(c.getLong(7)), Math.toIntExact(c.getLong(8)), Math.toIntExact(c.getLong(9)), title, intent, movable));
            }
        }
        return rows;
    }
    private static void restoreMissingScreens(SQLiteDatabase db, List<Item> restored) {
        if (!columns(db, "workspaceScreens").containsAll(List.of("_id", "screenRank"))) return;
        Set<Long> existing = new HashSet<>();
        long nextRank = 0;
        try (Cursor c = db.rawQuery("SELECT _id, screenRank FROM workspaceScreens", null)) {
            while (c.moveToNext()) {
                existing.add(c.getLong(0));
                nextRank = Math.max(nextRank, c.getLong(1) + 1);
            }
        }
        // Older Launcher3 stores pages explicitly. A reset can remove the backup's pages.
        long[] screens = restored.stream().filter(Item::workspace).mapToLong(Item::screen).distinct().sorted().toArray();
        for (long screen : screens) {
            if (!existing.add(screen)) continue;
            ContentValues values = new ContentValues();
            values.put("_id", screen);
            values.put("screenRank", nextRank++);
            db.insertOrThrow("workspaceScreens", null, values);
        }
    }
    private static GridInfo grid(Session s, List<Item> items) throws Exception {
        Grid observed = observedGrid(items);
        Matcher matcher = GRID_NAME.matcher(s.name);
        if (matcher.matches()) {
            Grid g = new Grid(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
            validate(items, g);
            return new GridInfo(g, true);
        }
        // These preference keys occur in all three checked APKs. Read only bounded preference
        // files; if no reliable current dimensions are available, never guess unused edge cells.
        int cols = 0, rows = 0;
        if (s.name.equals(s.target.suggestedDatabase())) {
            String prefs = checked(s.target.globalMountNamespace, "for f in " + quote(s.target.dataDir + "/shared_prefs/com.android.launcher3.prefs.xml")
                    + " " + quote(s.target.dataDir + "/shared_prefs/com.android.launcher3.device.prefs.xml")
                    + "; do if [ -f \"$f\" ]; then grep -E 'name=\"grid_num_(columns|rows)\"' \"$f\" || :; fi; done");
            Matcher m = Pattern.compile("name=\"grid_num_(columns|rows)\"[^>]*value=\"([0-9]+)\"").matcher(prefs);
            boolean ambiguous = false;
            while (m.find()) {
                try {
                    int value = Integer.parseInt(m.group(2));
                    if (m.group(1).equals("columns")) { ambiguous |= cols != 0 && cols != value; cols = value; }
                    else { ambiguous |= rows != 0 && rows != value; rows = value; }
                } catch (NumberFormatException ignored) { ambiguous = true; }
            }
            if (ambiguous) { cols = 0; rows = 0; }
        }
        if (cols >= observed.columns() && rows >= observed.rows() && cols <= MAX_GRID && rows <= MAX_GRID)
            return new GridInfo(new Grid(cols, rows), true);
        return new GridInfo(observed, false);
    }

    /** Export the coherent SQLite copy after merging its journal. */
    public static Result exportDatabase(Context context, Target expected, String database, OutputStream output) throws Exception {
        synchronized (LOCK) {
            Target target = recheck(context, expected, database);
            try (Session session = new Session(context, target, database)) {
                int count;
                try (SQLiteDatabase db = session.open()) {
                    requireSchema(db);
                    checkIntegrity(db);
                    count = readRows(context, db, profile(context)).size();
                    consolidate(db);
                }
                Files.copy(session.copy.toPath(), output);
                output.flush();
                return new Result(count, 0, "已备份桌面数据库，共 " + count + " 个项目");
            }
        }
    }

    private static File rollbackFile(Context context, Target t, String name) throws IOException {
        File dir = new File(context.getFilesDir(), "launcher-layout-rollback/" + t.userId + "/" + t.packageName + "/" + t.versionCode);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建回滚目录");
        return new File(dir,name);
    }
    private static void saveRollback(Session session, File snapshot) throws Exception {
        File dest = rollbackFile(session.context,session.target,session.name);
        File tmp = File.createTempFile("rollback-", ".db", dest.getParentFile());
        try {
            Files.copy(snapshot.toPath(),tmp.toPath(),StandardCopyOption.REPLACE_EXISTING);
            try (FileOutputStream out = new FileOutputStream(tmp,true)) { out.getFD().sync(); }
            Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } finally { tmp.delete(); }
    }

    private static void publish(Session session) throws Exception {
        if (new File(session.copy + "-wal").exists() || new File(session.copy + "-journal").exists())
            throw new IOException("数据库副本仍有未合并日志");
        String hash = sha256(session.copy);
        checked(session.target.globalMountNamespace,
                LauncherLayoutTransaction.publishCommand(session.target.packageName,session.target.userId,
                        session.path,session.copy.getAbsolutePath(),session.state,hash));
    }

    /** Recover the on-disk transaction marker left by a killed root process; never clears app data. */
    public static Result recoverInterrupted(Context context, Target expected, String database) throws Exception {
        synchronized (LOCK) {
            Target t = recheck(context,expected,database);
            String path = dbPath(t,database);
            checked(t.globalMountNamespace, "target=" + quote(path) + "\ntx=\"$target.arashi-transaction\"\n"
                    + "[ -d \"$tx\" ] && [ ! -L \"$tx\" ] || { echo '没有中断的事务'; exit 1; }\n"
                    + "[ \"$(stat -c '%u:%a' \"$tx\")\" = '0:700' ] || { echo '事务目录属主或权限异常'; exit 1; }\n"
                    + stop(t)
                    + "if [ ! -f \"$tx/committed\" ]; then\n"
                    + "  if [ -f \"$tx/replace_started\" ]; then "
                    + "[ -f \"$tx/original\" ] && [ ! -L \"$tx/original\" ] || { echo '缺少有效原始数据库'; exit 1; }; "
                    + "if [ ! \"$target\" -ef \"$tx/original\" ]; then rm -f \"$tx/restore\"; "
                    + "ln \"$tx/original\" \"$tx/restore\"; mv -f \"$tx/restore\" \"$target\"; fi; "
                    + "rm -f \"$target-wal\" \"$target-shm\" \"$target-journal\"; fi\n"
                    + "  for suffix in -wal -shm -journal; do "
                    + "if [ -f \"$tx/original$suffix\" ] && [ ! -L \"$tx/original$suffix\" ]; then rm -f \"$tx/restore$suffix\"; "
                    + "ln \"$tx/original$suffix\" \"$tx/restore$suffix\"; "
                    + "if [ \"$tx/restore$suffix\" -ef \"$target$suffix\" ]; then rm -f \"$tx/restore$suffix\"; "
                    + "else mv -f \"$tx/restore$suffix\" \"$target$suffix\"; fi; fi; done\n"
                    + "fi\nsync\nrm -rf \"$tx\"\n");
            return new Result(0,0,"中断事务已恢复");
        }
    }

    private static ContentValues positions(Item i) {
        ContentValues values = new ContentValues();
        values.put("container",i.container()); values.put("screen",i.screen());
        values.put("cellX",i.x()); values.put("cellY",i.y()); values.put("rank",i.rank());
        return values;
    }
    private static void updatePosition(SQLiteDatabase db, Item old, Item next) throws IOException {
        ContentValues values = positions(next);
        if (old.folder() && !old.title().equals(next.title())) values.put("title",next.title());
        if (db.update("favorites",values,"_id=?",new String[]{Long.toString(old.id())}) != 1)
            throw new IOException("桌面项目已变化");
    }
    private static void copyBaseline(Session s, File baseline) throws Exception {
        try (SQLiteDatabase db = s.open()) { requireSchema(db); consolidate(db); }
        Files.copy(s.copy.toPath(), baseline.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    public static Result compact(Context context, Target expected, String database) throws Exception {
        synchronized (LOCK) {
            Target t = recheck(context,expected,database);
            if (t.databases.size() > 1 && !t.openDatabases.equals(Set.of(database))) {
                String active = t.openDatabases.size() == 1 ? t.openDatabases.iterator().next() : "";
                throw new IOException(active.isEmpty()
                        ? "无法确认当前布局库。请先进入桌面，再回到 Arashi 重新检测"
                        : "桌面当前打开的是 " + active + "，请重新检测后补位");
            }
            Map<Long,Item> moved = new LinkedHashMap<>();
            long profile = profile(context);
            try (Session s = new Session(context,t,database)) {
                File baseline = new File(s.directory,"baseline.db");
                copyBaseline(s,baseline);
                try (SQLiteDatabase db = s.open()) {
                    List<Item> items = readRows(context,db,profile);
                    GridInfo g = grid(s,items);
                    List<Item> next = LauncherLayoutPlanner.compact(items,g.grid);
                    db.beginTransaction();
                    try {
                        for (int j = 0; j < items.size(); j++) {
                            Item old = items.get(j), row = next.get(j);
                            if (!old.samePosition(row)) {
                                updatePosition(db,old,row);
                                moved.put(row.id(),row);
                            }
                        }
                        db.setTransactionSuccessful();
                    } finally { db.endTransaction(); }
                    consolidate(db);
                }
                if (moved.isEmpty()) return new Result(0,0,"没有需要补位的普通图标");
                saveRollback(s,baseline);
                publish(s);
            }
            verifyCompactReload(context,t,database,profile,moved);
            return new Result(moved.size(),0,"桌面已重新加载，已核对 " + moved.size() + " 个补位后的图标");
        }
    }

    private static void verifyCompactReload(Context context, Target target, String database,
                                            long profile, Map<Long,Item> moved) throws Exception {
        String message = "已写入 " + database + "，但未确认桌面加载了该布局库";
        try {
            checked(target.globalMountNamespace, "am start -W --user " + target.userId
                    + " -a android.intent.action.MAIN -c android.intent.category.HOME -p " + quote(target.packageName));
        } catch (IOException error) {
            throw new IOException("已写入 " + database + "，但桌面启动失败：" + error.getMessage(),error);
        }
        for (int attempt = 0; attempt < 5; attempt++) {
            android.os.SystemClock.sleep(attempt == 0 ? 1000 : 500);
            try {
                Target current = recheck(context,target,database);
                if (!current.openDatabases.equals(Set.of(database))) {
                    if (current.openDatabases.size() == 1)
                        message = "已写入 " + database + "，但桌面重新加载的是 " + current.openDatabases.iterator().next();
                    continue;
                }
                try (Session s = new Session(context,current,database,false); SQLiteDatabase db = s.open()) {
                    long kept = readRows(context,db,profile).stream().filter(row -> {
                        Item planned = moved.get(row.id());
                        return planned != null && planned.type() == row.type()
                                && planned.profile() == row.profile() && planned.intent().equals(row.intent())
                                && planned.samePosition(row);
                    }).count();
                    if (kept == moved.size()) return;
                    message = "桌面重新加载后只保留了 " + kept + "/" + moved.size() + " 个补位位置（" + database + "）";
                }
            } catch (Exception error) {
                message = "已写入 " + database + "，但重新读取布局失败：" + error.getMessage();
            }
        }
        throw new IOException(message);
    }

    /** Replace the selected layout database with a validated SQLite backup. */
    public static Result restoreDatabase(Context context, Target expected, String database, InputStream input) throws Exception {
        synchronized (LOCK) {
            Target target = recheck(context, expected, database);
            try (Session session = new Session(context, target, database)) {
                File baseline = new File(session.directory, "baseline.db");
                copyBaseline(session, baseline);
                int version;
                try (SQLiteDatabase db = session.open()) {
                    version = db.getVersion();
                }
                // Copy the selected document into the private staging directory.
                try (OutputStream output = new FileOutputStream(session.copy)) {
                    byte[] buffer = new byte[8192];
                    int length;
                    while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
                }
                try (SQLiteDatabase db = session.open()) {
                    requireSchema(db);
                    checkIntegrity(db);
                    if (db.getVersion() != version) throw new IOException("数据库版本不同，无法还原");
                    consolidate(db);
                } catch (android.database.sqlite.SQLiteException error) {
                    throw new IOException("备份不是有效的桌面 SQLite 数据库", error);
                }
                saveRollback(session, baseline);
                publish(session);
                return new Result(0, 0, "已还原 " + database + "，返回桌面查看");
            }
        }
    }

    public static Result undo(Context context, Target expected, String database) throws Exception {
        synchronized (LOCK) {
            Target t = recheck(context,expected,database);
            File rollback = rollbackFile(context,t,database);
            if (!rollback.isFile()) throw new IOException("此布局库尚无可回滚的操作");
            try (Session s = new Session(context,t,database)) {
                int version;
                try (SQLiteDatabase db = s.open()) { requireSchema(db); consolidate(db); version = db.getVersion(); }
                Files.copy(rollback.toPath(),s.copy.toPath(),StandardCopyOption.REPLACE_EXISTING);
                try (SQLiteDatabase db = s.open()) {
                    requireSchema(db);
                    if (db.getVersion() != version) throw new IOException("数据库版本已变化，无法安全回滚");
                    consolidate(db);
                }
                publish(s);
                // Keep this snapshot if deletion fails; it is still a valid same-version snapshot.
                rollback.delete();
                return new Result(0,0,"已回滚到上次写入前的桌面布局");
            }
        }
    }
}
