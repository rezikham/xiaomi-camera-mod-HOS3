package io.martin.hypercameramod;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Activates either the Essential Moment ({@code XM_LEGEND}, 18 Pro style) or Leica Essential
 * ({@code LEICA}) cloud edit interface in {@code com.miui.mediaeditor} without modifying global
 * region flags or server billing checks, while preserving 14 Ultra Portrait refocus routing.
 */
final class LegendCloudHooks {
    private static final String TAG = "HyperCameraMod";
    private static final String PREFIX = "legend-cloud: ";
    private static final String PREFS_GROUP = "hypercameramod";
    private static final String PREF_MODE_KEY = "legend_cloud_mode";
    private static final String PROP_MODE = "debug.hyperlegend.mode";
    private static final String PREF_CN_HOST_KEY = "legend_cloud_cn_host";
    private static final String PROP_CN_HOST = "debug.hyperlegend.cn_host";
    private static final String CN_AI_AVATAR_HOST = "https://avatar-ai.sec.miui.com";

    private static final String METHOD_IS_REFOCUS_SUPPORT = "method_is_refocus_support";
    private static final String KEY_COMMON_IS_SUPPORT = "key_common_is_support";
    private static final String METHOD_IS_LEGEND_AVAILABLE = "method_is_legend_available";
    private static final String METHOD_IS_XM_LEGEND_AVAILABLE = "method_is_xm_legend_available";
    private static final String KEY_COMMON_IS_AVAILABLE = "key_common_is_available";

    enum Mode {
        /** Xiaomi 18 Pro / non-LCC 17U cloud UI (activity_legendary_mi.xml, h.XM_LEGEND). */
        ESSENTIAL_MOMENT,
        /** Leica Edition cloud UI (activity_legendary.xml, h.LEICA). */
        LEICA_ESSENTIAL,
        /** Stock MediaEditor behavior (keeps only method_is_refocus_support guard). */
        OFF
    }

    private record RecentTasksProfile(
            String name,
            String initClass,
            String registryClass,
            String enumClass,
            String factoryClass,
            int factoryArg) {}

    private static final RecentTasksProfile[] RECENT_TASKS_PROFILES = {
            // 17 Ultra Media Editor 2.10.43.0.6
            new RecentTasksProfile("17U-2.10.43.0.6", "fw.d", "s50.j", "s50.i", "fw.b", 0),
            // 18 Pro Media Editor 2.10.40.7
            new RecentTasksProfile("18P-2.10.40.7", "hw.d", "u50.k", "u50.j", "c90.d", 1),
    };

    private static final String[] XM_LEGEND_GATE_CANDIDATES = {
            "ft.s", // 17 Ultra 2.10.43.0.6
            "ft.t", // 18 Pro 2.10.40.7
    };

    private final XposedModule module;
    private final ClassLoader loader;
    private final Mode mode;
    private final boolean useCnHost;

    LegendCloudHooks(XposedModule module, ClassLoader loader) {
        this.module = module;
        this.loader = loader;
        this.mode = resolveMode();
        this.useCnHost = resolveUseCnHost();
    }

    void install() {
        hookGalleryProvider(mode);
        if (useCnHost) {
            hookCnAiCloudHost();
        }
        if (mode == Mode.OFF) {
            info("disabled (mode=OFF)");
            return;
        }
        boolean wantXm = mode == Mode.ESSENTIAL_MOMENT;
        boolean wantLeica = mode == Mode.LEICA_ESSENTIAL;
        info("active mode=" + mode + " (wantXm=" + wantXm + ", wantLeica=" + wantLeica + ")");

        hookLegendaryUiMode(wantXm);
        hookXmLegendGate(wantXm);
        if (wantLeica) {
            hookLeicaRecentTasksRegistration();
            hookLeicaNezhaFlag();
        }
    }

    private Mode resolveMode() {
        String prop = getSystemProperty(PROP_MODE, "").trim().toLowerCase();
        if ("off".equals(prop) || "disabled".equals(prop) || "none".equals(prop)) {
            return Mode.OFF;
        }
        if ("leica".equals(prop) || "leica_essential".equals(prop)) {
            return Mode.LEICA_ESSENTIAL;
        }
        if ("xm".equals(prop) || "essential".equals(prop) || "essential_moment".equals(prop)) {
            return Mode.ESSENTIAL_MOMENT;
        }
        try {
            SharedPreferences prefs = module.getRemotePreferences(PREFS_GROUP);
            if (prefs != null) {
                String pref = prefs.getString(PREF_MODE_KEY, "xm").trim().toLowerCase();
                if ("off".equals(pref)) {
                    return Mode.OFF;
                }
                if ("leica".equals(pref)) {
                    return Mode.LEICA_ESSENTIAL;
                }
            }
        } catch (Throwable t) {
            warn("cannot read " + PREF_MODE_KEY + ": " + t);
        }
        return Mode.ESSENTIAL_MOMENT;
    }

    private boolean resolveUseCnHost() {
        String prop = getSystemProperty(PROP_CN_HOST, "").trim().toLowerCase();
        if ("1".equals(prop) || "true".equals(prop) || "yes".equals(prop)) {
            return true;
        }
        if ("0".equals(prop) || "false".equals(prop) || "no".equals(prop)) {
            return false;
        }
        try {
            SharedPreferences prefs = module.getRemotePreferences(PREFS_GROUP);
            if (prefs != null) {
                return prefs.getBoolean(PREF_CN_HOST_KEY, false);
            }
        } catch (Throwable t) {
            warn("cannot read " + PREF_CN_HOST_KEY + ": " + t);
        }
        return false;
    }

    private static String getSystemProperty(String key, String fallback) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getDeclaredMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, fallback);
            return val instanceof String s ? s : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private void installProtective(Executable target, XposedInterface.Hooker hooker) {
        target.setAccessible(true);
        module.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker);
    }

    private void info(String message) {
        String msg = PREFIX + message;
        Log.i(TAG, msg);
        module.log(Log.INFO, TAG, msg);
    }

    private void warn(String message) {
        String msg = PREFIX + message;
        Log.w(TAG, msg);
        module.log(Log.WARN, TAG, msg);
    }

    private void error(String message, Throwable t) {
        String msg = PREFIX + message;
        Log.e(TAG, msg, t);
        module.log(Log.ERROR, TAG, msg, t);
    }

    /**
     * Unobfuscated ContentProvider queried by MIUIGallery to decide Portrait refocus routing and
     * whether Essential capsules are clickable.
     *
     * <p>18PM Flutter Gallery maps MakerNote V2 captures to {@code SpecialType.xiaomiEssential}
     * (gated on {@code method_is_xm_legend_available}) and V1-only captures to
     * {@code SpecialType.essentialPhoto} (gated on {@code method_is_legend_available}). Because
     * {@code ExifUtils.finalizeLegend()} writes both V1 and MakerNote V2 tags, both capability
     * flags must be {@code true} whenever {@code activeMode != Mode.OFF}; {@code LegendaryActivity}
     * selects its actual UI ({@code LEICA} vs {@code XM_LEGEND}) independently via {@code h$a.a()}.
     */
    private void hookGalleryProvider(Mode activeMode) {
        try {
            Class<?> provider = Class.forName(
                    "com.miui.mediaeditor.provider.MediaEditorProviderForGallery", false, loader);
            Method call = provider.getDeclaredMethod("call", String.class, String.class, Bundle.class);
            installProtective(call, chain -> {
                Object out = chain.proceed();
                if (!(out instanceof Bundle bundle)) {
                    return out;
                }
                String method = (String) chain.getArg(0);
                if (METHOD_IS_REFOCUS_SUPPORT.equals(method)) {
                    // 18PM Gallery only enables the Portrait capsule when MediaEditor does NOT
                    // claim refocus, then routes to ExtraPhoto (the stock 14U path).
                    bundle.putBoolean(KEY_COMMON_IS_SUPPORT, false);
                } else if (activeMode != Mode.OFF) {
                    if (METHOD_IS_LEGEND_AVAILABLE.equals(method)
                            || METHOD_IS_XM_LEGEND_AVAILABLE.equals(method)) {
                        bundle.putBoolean(KEY_COMMON_IS_AVAILABLE, true);
                    } else if (bundle.containsKey(METHOD_IS_LEGEND_AVAILABLE)
                            || bundle.containsKey(METHOD_IS_XM_LEGEND_AVAILABLE)) {
                        bundle.putBoolean(METHOD_IS_LEGEND_AVAILABLE, true);
                        bundle.putBoolean(METHOD_IS_XM_LEGEND_AVAILABLE, true);
                    }
                }
                return bundle;
            });
            info("hooked MediaEditorProviderForGallery.call");
        } catch (Throwable t) {
            error("failed to hook MediaEditorProviderForGallery.call", t);
        }
    }

    /**
     * Hooks com.miui.mediaeditor.legendary.h$a.a() which selects between h.LEICA (ordinal 0)
     * and h.XM_LEGEND (ordinal 1) for LegendaryActivity theme, fragment, dialogs, and notifications.
     */
    private void hookLegendaryUiMode(boolean wantXm) {
        try {
            Class<?> enumCls = Class.forName("com.miui.mediaeditor.legendary.h", false, loader);
            Method valuesMethod = enumCls.getDeclaredMethod("values");
            Object[] values = (Object[]) valuesMethod.invoke(null);
            if (values == null || values.length < 2) {
                warn("unexpected legendary.h enum values");
                return;
            }
            Object targetEnum = wantXm ? values[1] : values[0];

            Class<?> companion = Class.forName("com.miui.mediaeditor.legendary.h$a", false, loader);
            Method resolver = null;
            for (Method m : companion.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())
                        && m.getParameterCount() == 0
                        && m.getReturnType() == enumCls) {
                    resolver = m;
                    break;
                }
            }
            if (resolver == null) {
                warn("could not find static resolver in com.miui.mediaeditor.legendary.h$a");
                return;
            }
            installProtective(resolver, chain -> targetEnum);
            info("hooked " + companion.getName() + "." + resolver.getName() + "() -> " + targetEnum);
        } catch (Throwable t) {
            error("failed to hook com.miui.mediaeditor.legendary.h$a", t);
        }
    }

    /**
     * Hooks ft.s.a() (17U) / ft.t.a() (18P), structurally verified by its device Set containing
     * "madrid", "hongkong", and "nezha". Returning true also triggers LEGENDARY_MI registration
     * inside fw.d.a() / hw.d.a().
     */
    private void hookXmLegendGate(boolean wantXm) {
        for (String name : XM_LEGEND_GATE_CANDIDATES) {
            try {
                Class<?> cls = Class.forName(name, false, loader);
                if (!hasXmLegendDeviceSet(cls)) {
                    continue;
                }
                for (Method m : cls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 0
                            && m.getReturnType() == boolean.class) {
                        installProtective(m, chain -> wantXm);
                        info("hooked " + name + "." + m.getName() + "() -> " + wantXm);
                        return;
                    }
                }
            } catch (ClassNotFoundException ignored) {
                // Try next candidate build profile.
            } catch (Throwable t) {
                error("error inspecting " + name, t);
            }
        }
        warn("no matching xm_legend gate class found");
    }

    private static boolean hasXmLegendDeviceSet(Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            if (!Set.class.isAssignableFrom(f.getType())) {
                continue;
            }
            try {
                f.setAccessible(true);
                Object val = f.get(null);
                if (val instanceof Set<?> set
                        && set.contains("madrid")
                        && set.contains("hongkong")
                        && set.contains("nezha")) {
                    return true;
                }
            } catch (Throwable ignored) {
                // Ignore inaccessible fields.
            }
        }
        return false;
    }

    /**
     * In LEICA_ESSENTIAL mode on Global/EEA ROMs or non-LCC devices, fw.d.a() / hw.d.a() skips
     * registering the LEGENDARY recent-tasks tab because (rt.a.g() && isCnRegion) is false.
     * Register it cleanly after init runs without spoofing global region flags.
     */
    private void hookLeicaRecentTasksRegistration() {
        for (RecentTasksProfile p : RECENT_TASKS_PROFILES) {
            try {
                Class<?> initCls = Class.forName(p.initClass, false, loader);
                Class<?> regCls = Class.forName(p.registryClass, false, loader);
                Class<?> enumCls = Class.forName(p.enumClass, false, loader);
                Class<?> factoryCls = Class.forName(p.factoryClass, false, loader);

                Method initMethod = initCls.getDeclaredMethod("a");
                Object legendaryEnum = enumCls.getDeclaredMethod("valueOf", String.class)
                        .invoke(null, "LEGENDARY");
                Constructor<?> factoryCtor = factoryCls.getDeclaredConstructor(int.class);
                factoryCtor.setAccessible(true);

                Field mapField = findConcurrentMapField(regCls);
                Method registerMethod = findRegisterMethod(regCls, enumCls);
                if (mapField == null || registerMethod == null) {
                    continue;
                }

                mapField.setAccessible(true);
                registerMethod.setAccessible(true);

                installProtective(initMethod, chain -> {
                    Object res = chain.proceed();
                    try {
                        ConcurrentHashMap<?, ?> map = (ConcurrentHashMap<?, ?>) mapField.get(null);
                        if (map != null && !map.containsKey(legendaryEnum)) {
                            Object factory = factoryCtor.newInstance(p.factoryArg);
                            registerMethod.invoke(null, legendaryEnum, factory);
                            info("registered LEGENDARY recent-tasks tab (" + p.name + ")");
                        }
                    } catch (Throwable t) {
                        error("failed to register LEGENDARY tab (" + p.name + ")", t);
                    }
                    return res;
                });
                info("hooked " + p.initClass + ".a() for LEICA recent-tasks (" + p.name + ")");
                return;
            } catch (ClassNotFoundException | NoSuchMethodException | IllegalArgumentException ignored) {
                // Try next build profile.
            } catch (Throwable t) {
                error("error hooking recent tasks for " + p.name, t);
            }
        }
        warn("no matching recent-tasks profile found for LEICA mode");
    }

    /**
     * Hooks {@code rt.a.g()} (MediaEditor's {@code isLeicaNezha()} check:
     * {@code Build.DEVICE == "nezha" && ro.theme_customize == "LCC"}) when {@code LEICA_ESSENTIAL}
     * mode is active, enabling 17U LCC filters/watermarks and {@code deviceType = 1} in
     * {@code LegendCloudManager}.
     */
    private void hookLeicaNezhaFlag() {
        try {
            Class<?> cls = Class.forName("rt.a", false, loader);
            cls.getDeclaredField("G");
            String[] requiredBooleans = {"g", "a", "b", "h", "i"};
            Method gMethod = null;
            for (String name : requiredBooleans) {
                Method m = cls.getDeclaredMethod(name);
                if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) {
                    warn("rt.a." + name + "() has unexpected signature");
                    return;
                }
                if ("g".equals(name)) {
                    gMethod = m;
                }
            }
            if (gMethod == null) {
                return;
            }
            installProtective(gMethod, chain -> Boolean.TRUE);
            info("hooked rt.a.g() -> true (17U LCC filters/watermarks & deviceType=1)");
        } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException e) {
            warn("rt.a.g() not matched on this MediaEditor build");
        } catch (Throwable t) {
            error("failed to hook rt.a.g()", t);
        }
    }

    /**
     * Routes {@code nm.d$a.AI_AVATAR} requests in {@code nm.d.a(...)} to the CN AI-Cloud host
     * ({@code https://avatar-ai.sec.miui.com}) when enabled by the user, avoiding Global SGP
     * {@code errorCode=20090002} ({@code ai_platform.ai_billing_record} missing). Does not spoof
     * {@code deviceName}/{@code androidId} or bypass server-side billing/quota checks.
     */
    private void hookCnAiCloudHost() {
        try {
            Class<?> hostResolver = Class.forName("nm.d", false, loader);
            java.util.concurrent.atomic.AtomicBoolean logged =
                    new java.util.concurrent.atomic.AtomicBoolean(false);
            int hookedCount = 0;
            for (Method m : hostResolver.getDeclaredMethods()) {
                if (!"a".equals(m.getName()) || m.getReturnType() != String.class) {
                    continue;
                }
                Class<?>[] params = m.getParameterTypes();
                if (params.length < 3) {
                    continue;
                }
                int n = params.length;
                if (!Enum.class.isAssignableFrom(params[n - 3])
                        || params[n - 2] != String.class
                        || params[n - 1] != String.class) {
                    continue;
                }
                installProtective(m, chain -> {
                    int argCount = chain.getArgs().size();
                    if (argCount >= 3) {
                        Object enumArg = chain.getArg(argCount - 3);
                        Object cnUrl = chain.getArg(argCount - 2);
                        if (enumArg instanceof Enum<?>
                                && "AI_AVATAR".equals(((Enum<?>) enumArg).name())) {
                            String target = (cnUrl instanceof String
                                    && ((String) cnUrl).startsWith("https://"))
                                    ? (String) cnUrl
                                    : CN_AI_AVATAR_HOST;
                            if (logged.compareAndSet(false, true)) {
                                info("routed AI_AVATAR host -> " + target);
                            }
                            return target;
                        }
                    }
                    return chain.proceed();
                });
                hookedCount++;
            }
            if (hookedCount > 0) {
                info("hooked nm.d.a for CN AI-Cloud host routing (" + hookedCount + " method(s))");
            } else {
                warn("nm.d.a(Enum, String, String) not matched on this MediaEditor build");
            }
        } catch (ClassNotFoundException e) {
            warn("nm.d not found on this MediaEditor build");
        } catch (Throwable t) {
            error("failed to hook nm.d.a", t);
        }
    }

    private static Field findConcurrentMapField(Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())
                    && ConcurrentHashMap.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        return null;
    }

    private static Method findRegisterMethod(Class<?> regCls, Class<?> enumCls) {
        for (Method m : regCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 2
                    && m.getParameterTypes()[0] == enumCls) {
                return m;
            }
        }
        return null;
    }
}
