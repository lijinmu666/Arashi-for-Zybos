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

    /** Close gaps within each page, starting at its first occupied row. */
    public static List<Item> compact(List<Item> items, Grid grid) {
        validate(items, grid);
        Map<Long, List<Item>> pages = new HashMap<>();
        for (Item item : items) {
            if (item.workspace()) pages.computeIfAbsent(item.screen, id -> new ArrayList<>()).add(item);
        }
        Map<Long, Item> replacements = new HashMap<>();
        for (List<Item> page : pages.values()) {
            page.sort(Comparator.comparingInt(Item::y).thenComparingInt(Item::x));
            boolean[] occupied = new boolean[grid.columns * grid.rows];
            List<Item> moving = new ArrayList<>();
            for (Item item : page) {
                if (item.movable && item.spanX == 1 && item.spanY == 1) {
                    moving.add(item);
                } else {
                    for (int y = item.y; y < item.y + item.spanY; y++) {
                        Arrays.fill(occupied, y * grid.columns + item.x,
                                y * grid.columns + item.x + item.spanX, true);
                    }
                }
            }
            int slot = page.get(0).y * grid.columns;
            for (Item item : moving) {
                while (occupied[slot]) slot++;
                replacements.put(item.id, item.at(DESKTOP, item.screen,
                        slot % grid.columns, slot / grid.columns, item.rank));
                slot++;
            }
        }
        return items.stream().map(item -> replacements.getOrDefault(item.id, item))
                .collect(java.util.stream.Collectors.toList());
    }
}
