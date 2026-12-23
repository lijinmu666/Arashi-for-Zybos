package com.lijinmu.arashi.xposed;

public final class ModuleRuntimeStatusCheck {
    private static void check(ModuleRuntimeStatus expected, ModuleRuntimeStatus.Assessment assessment,
                              boolean connected) {
        ModuleRuntimeStatus actual = assessment.finish(connected);
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) {
        ModuleRuntimeStatus.Assessment fresh = new ModuleRuntimeStatus.Assessment(true, true);
        check(ModuleRuntimeStatus.INACTIVE, fresh, false);
        check(ModuleRuntimeStatus.PENDING, fresh, true); // enabled, before reboot
        fresh.observe(true, false, false); // previous generation of system_server
        fresh.observe(false, true, false);
        check(ModuleRuntimeStatus.PENDING, fresh, true);
        fresh.observe(false, false, true); // an ordinary scope has restarted
        check(ModuleRuntimeStatus.PARTIAL, fresh, true);
        check(ModuleRuntimeStatus.INACTIVE, fresh, false); // disconnected, regardless of cached state

        ModuleRuntimeStatus.Assessment partial = new ModuleRuntimeStatus.Assessment(true, true);
        partial.observe(false, true, true); // SystemUI injected, system_server not yet
        check(ModuleRuntimeStatus.PARTIAL, partial, true);
        partial.observe(true, false, true);
        check(ModuleRuntimeStatus.ACTIVE, partial, true); // other ordinary apps may be closed

        ModuleRuntimeStatus.Assessment appOnly = new ModuleRuntimeStatus.Assessment(false, false);
        check(ModuleRuntimeStatus.PENDING, appOnly, true);
        appOnly.observe(false, false, true);
        check(ModuleRuntimeStatus.ACTIVE, appOnly, true);
        appOnly.observe(false, false, false); // another live target is stale/reloading
        check(ModuleRuntimeStatus.PARTIAL, appOnly, true);

        System.out.println("PASS: module runtime status classification");
    }
}
