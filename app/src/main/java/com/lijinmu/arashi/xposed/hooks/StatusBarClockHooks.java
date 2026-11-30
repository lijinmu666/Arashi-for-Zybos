package com.lijinmu.arashi.xposed.hooks;

import android.content.res.Resources;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.Log;
import android.widget.TextView;
import android.view.View;
import android.view.ViewParent;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import com.lijinmu.arashi.xposed.StatusBarClockFormat;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Calendar;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;

/** Status bar date extension for the supplied Android 12 and 14 SystemUI builds. */
public final class StatusBarClockHooks {
    private static final String TAG = "[Arashi-Clock]";
    private static final Map<TextView, ClockState> CLOCKS = new WeakHashMap<>();

    private static final class ClockState {
        final WeakReference<ViewParent> parent;
        final int id;
        final boolean statusClock;
        final StatusBarClockFormat.Cache date = new StatusBarClockFormat.Cache();
        Locale locale;
        String pattern;
        Typeface originalTypeface;
        boolean originalFakeBold;
        boolean fontActive;
        Typeface clockTypeface;
        int weight = -1;
        WeakReference<TextView> battery = new WeakReference<>(null);
        ClockState(TextView view) {
            parent = new WeakReference<>(view.getParent());
            id = view.getId();
            statusClock = isStatusClock(view);
        }
    }

    private StatusBarClockHooks() {}

    public static void hookSystemUI(XposedModule module, ClassLoader loader) {
        try {
            Class<?> clock = Class.forName("com.android.systemui.statusbar.policy.Clock", false, loader);
            Method smallTime = Reflect.findMethodExact(clock, "getSmallTime");
            Field calendar = clock.getDeclaredField("mCalendar");
            calendar.setAccessible(true);
            if (smallTime == null) throw new NoSuchMethodException("getSmallTime");
            module.hook(smallTime).intercept(chain -> {
                // Initialize the native time/accessibility formatters and preserve
                // AM/PM spans, 12/24-hour settings and optional seconds.
                Object original = chain.proceed();
                TextView view = (TextView) chain.getThisObject();
                boolean enabled = ConfigManager.isEnabledCached(HookConfig.KEY_STATUS_BAR_DATE);
                if (!enabled) {
                    ClockState previous = CLOCKS.get(view);
                    if (previous != null) restoreFont(view, previous);
                    return original;
                }
                if (!(original instanceof CharSequence)) return original;
                ClockState state = CLOCKS.get(view);
                if (state == null || state.parent.get() != view.getParent() || state.id != view.getId()) {
                    if (state != null) restoreFont(view, state);
                    state = new ClockState(view);
                    CLOCKS.put(view, state);
                }
                if (!state.statusClock) return original;
                try {
                    Calendar current = (Calendar) calendar.get(view);
                    if (current != null) {
                        syncFont(view, state);
                        Locale locale = view.getResources().getConfiguration().getLocales().get(0);
                        if (!locale.equals(state.locale)) {
                            state.locale = locale;
                            state.pattern = DateFormat.getBestDateTimePattern(locale, "MMMdEEE");
                        }
                        String suffix = state.date.suffix(current, locale, state.pattern);
                        // Native plain strings can stay plain: creating a spanned
                        // buffer every second needlessly increases TextView work.
                        return original instanceof Spanned
                                ? new SpannableStringBuilder((CharSequence) original).append(suffix)
                                : original.toString() + suffix;
                    }
                } catch (Exception error) {
                    restoreFont(view, state);
                    Log.w(TAG, "Unable to format status bar date", error);
                }
                return original;
            });
            // Keep the native contentDescription/updateClock pipeline untouched.
            // Replacing its description twice per second creates redundant
            // accessibility events; the system still announces its native time.
            Log.i(TAG, "Status bar date hooks registered");
        } catch (Throwable error) { Log.w(TAG, "Status bar date hooks unavailable", error); }
    }

    private static Typeface androidClock;

    private static Typeface androidClock() {
        if (androidClock == null) {
            try {
                androidClock = Typeface.createFromFile("/system/fonts/AndroidClock.ttf");
            } catch (RuntimeException missingFile) {
                // Some vendor images register the font as a family instead.
                androidClock = Typeface.create("AndroidClock", Typeface.NORMAL);
            }
        }
        return androidClock;
    }

    private static void syncFont(TextView view, ClockState state) {
        if (!state.fontActive) {
            state.originalTypeface = view.getTypeface();
            state.originalFakeBold = view.getPaint().isFakeBoldText();
            state.fontActive = true;
        }
        TextView battery = state.battery.get();
        if (battery == null || battery.getParent() == null) {
            View host = statusBarHost(view);
            int id = view.getResources().getIdentifier("battery_percentage_view", "id", "com.android.systemui");
            View candidate = host == null || id == 0 ? null : host.findViewById(id);
            battery = candidate instanceof TextView ? (TextView) candidate : null;
            state.battery = new WeakReference<>(battery);
        }
        Typeface batteryFont = battery == null ? null : battery.getTypeface();
        // The percentage may be hidden. Its Clock text appearance uses normal weight.
        int weight = batteryFont == null ? 400 : batteryFont.getWeight();
        if (battery != null && battery.getPaint().isFakeBoldText()) weight = Math.max(700, weight);
        if (state.clockTypeface == null || state.weight != weight) {
            state.clockTypeface = Typeface.create(androidClock(), weight, false);
            state.weight = weight;
        }
        if (!state.clockTypeface.equals(view.getTypeface())) view.setTypeface(state.clockTypeface);
        view.getPaint().setFakeBoldText(false);
    }

    private static void restoreFont(TextView view, ClockState state) {
        if (!state.fontActive) return;
        view.setTypeface(state.originalTypeface);
        view.getPaint().setFakeBoldText(state.originalFakeBold);
        state.fontActive = false;
    }

    private static View statusBarHost(TextView view) {
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            for (Class<?> type = parent.getClass(); type != null; type = type.getSuperclass()) {
                if (type.getName().equals("com.android.systemui.statusbar.phone.PhoneStatusBarView")) return (View) parent;
            }
        }
        return null;
    }

    private static boolean isStatusClock(TextView view) {
        // QS and other clocks must keep their original text and layout.
        if (view.getId() <= 0) return false;
        try {
            if (!"clock".equals(view.getResources().getResourceEntryName(view.getId()))) return false;
        } catch (Resources.NotFoundException ignored) { return false; }
        return statusBarHost(view) != null;
    }
}
