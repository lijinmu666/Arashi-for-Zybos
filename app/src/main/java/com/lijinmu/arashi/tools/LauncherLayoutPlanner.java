package com.lijinmu.arashi.tools;

import java.util.*;

/** Pure layout rules, independent of Android/SQLite. Never changes a non-workspace item in compaction. */
public final class LauncherLayoutPlanner {
    public static final long DESKTOP = -100, HOTSEAT = -101;
    public static final int MAX_GRID = 30, MAX_ITEMS = 5000;

    private LauncherLayoutPlanner() {}

    public record Item(long id, int type, long profile, long container, long screen,
                       int x, int y, int spanX, int spanY, int rank,
                       String title, String intent, boolean movable) {
        public Item at(long container, long screen, int x, int y, int rank) {
            return new Item(id, type, profile, container, screen, x, y, spanX, spanY, rank, title, intent, movable);
        }
        public Item withId(long id) {
            return new Item(id, type, profile, container, screen, x, y, spanX, spanY, rank, title, intent, movable);
        }
        public boolean workspace() { return container == DESKTOP; }
        public boolean folder() { return type == 2; }
        public boolean samePosition(Item other) {
            return container == other.container && screen == other.screen && x == other.x
                    && y == other.y && rank == other.rank;
        }
    }

    public record Grid(int columns, int rows) {
        public Grid {
            if (columns < 1 || columns > MAX_GRID || rows < 1 || rows > MAX_GRID)
                throw new IllegalArgumentException("无法识别桌面网格");
        }
    }

    private record Cell(long screen, int x, int y) {}
    private record Slot(long container, long position) {}

    /** Validate only real desktop/Dock slots. Unknown vendor containers are left as-is. */
    public static void validate(List<Item> items, Grid grid) {
        if (items.size() > MAX_ITEMS) throw new IllegalArgumentException("桌面项目数量超出安全范围");
        Set<Long> ids = new HashSet<>();
        Set<Cell> occupied = new HashSet<>();
        Set<Slot> dock = new HashSet<>();
        for (Item item : items) {
            if (item.id < 0 || !ids.add(item.id)) throw new IllegalArgumentException("桌面项目 ID 无效或重复");
            if (item.workspace()) {
                if (item.screen < 0 || item.x < 0 || item.y < 0 || item.spanX < 1 || item.spanY < 1
                        || item.spanX > grid.columns || item.spanY > grid.rows
                        || item.x > grid.columns - item.spanX || item.y > grid.rows - item.spanY)
                    throw new IllegalArgumentException("桌面项目超出网格：" + item.title);
                for (int y = item.y; y < item.y + item.spanY; y++)
                    for (int x = item.x; x < item.x + item.spanX; x++)
                        if (!occupied.add(new Cell(item.screen, x, y)))
                            throw new IllegalArgumentException("桌面位置冲突：" + item.title);
            } else if (item.container == HOTSEAT) {
                if (item.screen < 0 || item.screen > 100 || !dock.add(new Slot(HOTSEAT, item.screen)))
                    throw new IllegalArgumentException("Dock 位置冲突：" + item.title);
            }
        }
        // A vendor-specific container need not reference a normal folder. Detect ranks
        // only in containers that actually are Launcher3 folders.
        Set<Long> folders = new HashSet<>();
        for (Item item : items) if (item.folder()) folders.add(item.id);
        Set<Slot> ranks = new HashSet<>();
        for (Item item : items) if (folders.contains(item.container)) {
            if (item.id == item.container || item.folder() || item.rank < 0
                    || !ranks.add(new Slot(item.container, item.rank)))
                throw new IllegalArgumentException("文件夹内部位置冲突：" + item.title);
        }
    }

    public static Grid observedGrid(List<Item> items) {
        int cols = 1, rows = 1;
        for (Item item : items) if (item.workspace()) {
            if (item.x < 0 || item.y < 0 || item.spanX < 1 || item.spanY < 1
                    || item.x > MAX_GRID || item.y > MAX_GRID || item.spanX > MAX_GRID || item.spanY > MAX_GRID)
                throw new IllegalArgumentException("桌面坐标无效");
            cols = Math.max(cols, item.x + item.spanX);
            rows = Math.max(rows, item.y + item.spanY);
        }
        return new Grid(cols, rows);
    }

    /** Stable cross-page packing, only in existing pages, preserving widgets, Dock, and folder children. */
    public static List<Item> compact(List<Item> items, Grid grid, List<Long> pageOrder) {
        validate(items, grid);
        Map<Long, Integer> pageRanks = new HashMap<>();
        List<Long> pages = new ArrayList<>();
        Set<Long> actualPages = new TreeSet<>();
        for (Item item : items) if (item.workspace()) actualPages.add(item.screen);
        for (Long page : pageOrder) if (actualPages.remove(page)) pages.add(page);
        pages.addAll(actualPages);
        for (int i = 0; i < pages.size(); i++) pageRanks.put(pages.get(i), i);

        List<Item> moving = new ArrayList<>();
        Set<Cell> blocked = new HashSet<>();
        for (Item item : items) if (item.workspace()) {
            if (item.movable && item.spanX == 1 && item.spanY == 1) moving.add(item);
            else for (int y = item.y; y < item.y + item.spanY; y++)
                for (int x = item.x; x < item.x + item.spanX; x++)
                    blocked.add(new Cell(item.screen, x, y));
        }
        // Some Launcher3 configurations reserve the first row for QSB/learning content.
        // Only use it if it already contains a workspace item.
        if (!pages.isEmpty()) {
            long first = pages.get(0);
            boolean rowUsed = items.stream().anyMatch(i -> i.workspace() && i.screen == first && i.y == 0);
            if (!rowUsed) for (int x = 0; x < grid.columns; x++) blocked.add(new Cell(first, x, 0));
        }
        moving.sort(Comparator.comparingInt((Item i) -> pageRanks.get(i.screen))
                .thenComparingInt(Item::y).thenComparingInt(Item::x).thenComparingLong(Item::id));

        Map<Long, Item> replacements = new HashMap<>();
        int next = 0;
        outer: for (long page : pages)
            for (int y = 0; y < grid.rows; y++)
                for (int x = 0; x < grid.columns; x++) {
                    if (next == moving.size()) break outer;
                    if (blocked.contains(new Cell(page, x, y))) continue;
                    Item old = moving.get(next++);
                    replacements.put(old.id, old.at(DESKTOP, page, x, y, old.rank));
                }
        if (next != moving.size()) throw new IllegalArgumentException("没有足够的安全位置");
        List<Item> result = items.stream().map(i -> replacements.getOrDefault(i.id, i)).collect(java.util.stream.Collectors.toList());
        validate(result, grid);
        return result;
    }
}
