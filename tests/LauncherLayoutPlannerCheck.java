package com.lijinmu.arashi.tools;

import java.util.*;
import static com.lijinmu.arashi.tools.LauncherLayoutPlanner.*;

public final class LauncherLayoutPlannerCheck {
    private static Item item(long id, int type, long container, long screen, int x, int y, int w, int h, int rank, boolean movable) {
        return new Item(id,type,0,container,screen,x,y,w,h,rank,"item"+id,"",movable);
    }
    private static void require(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }
    private static Item find(List<Item> items, long id) {
        return items.stream().filter(i -> i.id()==id).findFirst().orElseThrow();
    }
    private static void rejects(Runnable block) {
        try { block.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("expected rejection");
    }
    public static void main(String[] ignored) {
        Grid grid = new Grid(4,3);
        Item widget = item(1,4,DESKTOP,5,0,0,2,1,0,false);
        Item fixed = item(2,0,DESKTOP,5,3,0,1,1,0,false);
        Item app = item(3,0,DESKTOP,5,2,1,1,1,0,true);
        Item folder = item(4,2,DESKTOP,9,3,2,1,1,0,true);
        Item child = item(5,0,4,0,0,0,1,1,0,true);
        Item hotseat = item(6,0,HOTSEAT,4,4,0,1,1,0,true);
        List<Item> before=List.of(widget,fixed,app,folder,child,hotseat);
        List<Item> after=compact(before,grid,List.of(5L,9L));
        require(find(after,3).screen()==5 && find(after,3).x()==2 && find(after,3).y()==0,"app fills first free slot");
        require(find(after,4).screen()==5 && find(after,4).x()==0 && find(after,4).y()==1,"folder moves across pages");
        for (long id : List.of(1L,2L,5L,6L)) require(find(after,id).equals(find(before,id)),"fixed item changed");
        require(compact(after,grid,List.of(5L,9L)).equals(after),"compaction must be idempotent");
        require(observedGrid(before).equals(grid),"observed bounds");
        Item qsbApp = item(10,0,DESKTOP,0,2,2,1,1,0,true);
        Item qsbAfter = compact(List.of(qsbApp),grid,List.of()).get(0);
        require(qsbAfter.y()==1 && qsbAfter.x()==0,"reserve empty first row");
        rejects(()->validate(List.of(widget,item(8,0,DESKTOP,5,1,0,1,1,0,true)),grid));
        rejects(()->validate(List.of(app,item(8,0,DESKTOP,5,4,0,1,1,0,true)),grid));
        rejects(()->validate(List.of(folder,child,item(8,0,4,0,1,0,1,1,0,true)),grid));
        require(compact(List.of(),grid,List.of()).isEmpty(),"empty workspace");
        List<Item> reversed=compact(List.of(item(21,0,DESKTOP,10,1,0,1,1,0,true),
                item(22,0,DESKTOP,2,3,0,1,1,0,true)),grid,List.of(10L,2L));
        require(find(reversed,21).screen()==10 && find(reversed,22).screen()==10
                && find(reversed,21).x()<find(reversed,22).x(),"explicit screen order kept");
        System.out.println("Launcher layout planner checks passed");
    }
}
