package dev.ragdoll.forge.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/** Color-only decals cannot cast shadows. Iris/Oculus also fires level render events in its shadow pass. */
final class ShaderPass {
    private ShaderPass() {}
    private static MethodHandle shadow = findShadowPass();

    private static MethodHandle findShadowPass() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            if (instance != null) return MethodHandles.publicLookup()
                    .unreflect(api.getMethod("isRenderingShadowPass")).bindTo(instance);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // No shader mod, or an older API.
        }
        return null;
    }

    static boolean shadows() {
        if (shadow == null) return false;
        try {
            return (boolean) shadow.invokeExact();
        } catch (Throwable error) {
            if (error instanceof Error fatal && !(error instanceof LinkageError)) throw fatal;
            shadow = null;
            return false;
        }
    }
}
