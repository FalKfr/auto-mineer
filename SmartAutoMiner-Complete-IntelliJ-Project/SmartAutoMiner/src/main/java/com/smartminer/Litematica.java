package com.smartminer;

import net.fabricmc.loader.api.FabricLoader;

import java.util.List;

/** Reads the placed schematic's bounding box from Litematica through reflection (no hard dependency). */
public final class Litematica {
    private Litematica() {}

    public static boolean present() {
        return FabricLoader.getInstance().isModLoaded("litematica");
    }

    /** @return {minX, minY, minZ, maxX, maxY, maxZ} (inclusive) or null if no placement. */
    public static int[] enclosing() {
        if (!present()) return null;
        try {
            Class<?> dm = Class.forName("fi.dy.masa.litematica.data.DataManager");
            Object mgr = dm.getMethod("getSchematicPlacementManager").invoke(null);
            Object placement = mgr.getClass().getMethod("getSelectedSchematicPlacement").invoke(mgr);
            if (placement == null) {
                Object list = mgr.getClass().getMethod("getAllSchematicsPlacements").invoke(mgr);
                if (list instanceof List<?> l && !l.isEmpty()) placement = l.get(l.size() - 1);
            }
            if (placement == null) return null;

            Object box;
            try {
                box = placement.getClass().getMethod("getEnclosingBox").invoke(placement);
            } catch (NoSuchMethodException e) {
                box = placement.getClass().getMethod("getEclosingBox").invoke(placement); // old typo'd name
            }
            if (box == null) return null;
            return new int[]{
                    num(box, "minX"), num(box, "minY"), num(box, "minZ"),
                    num(box, "maxX"), num(box, "maxY"), num(box, "maxZ")};
        } catch (Throwable t) {
            return null;
        }
    }

    private static int num(Object o, String name) throws Exception {
        try {
            return o.getClass().getField(name).getInt(o);
        } catch (NoSuchFieldException e) {
            String getter = "get" + Character.toUpperCase(name.charAt(0)) + name.substring(1);
            return ((Number) o.getClass().getMethod(getter).invoke(o)).intValue();
        }
    }
}
