package com.lijinmu.arashi.xposed;

/** Homepage status describes the installed module generation, not individual Hook switches. */
public enum ModuleRuntimeStatus {
    INACTIVE, PENDING, PARTIAL, ACTIVE;

    static final class Assessment {
        private final boolean needsSystem;
        private final boolean needsSystemUi;
        private boolean systemCurrent;
        private boolean systemUiCurrent;
        private boolean pending;
        private int currentTargets;

        Assessment(boolean needsSystem, boolean needsSystemUi) {
            this.needsSystem = needsSystem;
            this.needsSystemUi = needsSystemUi;
        }

        void observe(boolean system, boolean systemUi, boolean upToDate) {
            if (upToDate) {
                currentTargets++;
                systemCurrent |= system;
                systemUiCurrent |= systemUi;
            } else {
                pending = true;
            }
        }

        ModuleRuntimeStatus finish(boolean connected) {
            if (!connected) return INACTIVE;
            if (currentTargets == 0) return PENDING;
            return pending || (needsSystem && !systemCurrent) || (needsSystemUi && !systemUiCurrent)
                    ? PARTIAL : ACTIVE;
        }
    }
}
