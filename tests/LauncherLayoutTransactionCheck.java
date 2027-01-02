package com.lijinmu.arashi.tools;

public final class LauncherLayoutTransactionCheck {
    public static void main(String[] args) {
        if (args.length == 1) {
            System.out.print("set -e\nd=" + LauncherLayoutTransaction.quote(args[0]) + "\n"
                    + LauncherLayoutTransaction.openDatabases("com.android.launcher3"));
            return;
        }
        if (args.length != 4) throw new IllegalArgumentException("target source fingerprint hash");
        System.out.print("set -e\n" + LauncherLayoutTransaction.publishCommand("com.android.launcher3",0,
                args[0],args[1],args[2],args[3]));
    }
}
