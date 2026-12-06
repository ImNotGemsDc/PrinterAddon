package com.printer.addon;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LitematicaPrinter extends Module {
    public enum Mode { Click, Direct }

    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Double> range = sg.add(new DoubleSetting.Builder().name("range").defaultValue(4.5).min(1).sliderMax(6).build());
    private final Setting<Integer> delay = sg.add(new IntSetting.Builder().name("delay").defaultValue(2).min(0).sliderMax(10).build());
    private final Setting<Mode> mode = sg.add(new EnumSetting.Builder<Mode>().name("mode").defaultValue(Mode.Click).build());
    private final Setting<Boolean> layers = sg.add(new BoolSetting.Builder().name("respect-layers").defaultValue(true).build());
    private final Setting<Boolean> revert = sg.add(new BoolSetting.Builder().name("revert-view").defaultValue(true).build());

    private final Map<BlockPos, Integer> recent = new HashMap<>();
    private final Map<BlockPos, Integer> tries = new HashMap<>();
    private Method getWorld;
    private Method getLayer;
    private Method layerCheck;
    private Method direct;
    private Method setEasy;
    private Object cfgObj;
    private boolean prevEasy;
    private int age;
    private int timer;

    public LitematicaPrinter() {
        super(Categories.World, "litematica-printer", "Builds the loaded schematic using Litematica's Easy Place.");
    }

    @Override
    public void onActivate() {
        recent.clear();
        tries.clear();
        layerCheck = null;
        try {
            getWorld = Class.forName("fi.dy.masa.litematica.world.SchematicWorldHandler").getMethod("getSchematicWorld");
            getLayer = Class.forName("fi.dy.masa.litematica.data.DataManager").getMethod("getRenderLayerRange");
            direct = Class.forName("fi.dy.masa.litematica.util.WorldUtils").getMethod("doEasyPlaceAction", MinecraftClient.class);
        } catch (Throwable t) {
            if (getWorld == null || getLayer == null) {
                toggle();
                return;
            }
        }
        try {
            Object cfg = Class.forName("fi.dy.masa.litematica.config.Configs$Generic").getField("EASY_PLACE_MODE").get(null);
            prevEasy = (boolean) cfg.getClass().getMethod("getBooleanValue").invoke(cfg);
            setEasy = cfg.getClass().getMethod("setBooleanValue", boolean.class);
            setEasy.invoke(cfg, true);
            cfgObj = cfg;
        } catch (Throwable t) {
            setEasy = null;
        }
    }

    @Override
    public void onDeactivate() {
        try {
            if (setEasy != null && cfgObj != null) setEasy.invoke(cfgObj, prevEasy);
        } catch (Throwable t) {
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null || getWorld == null) return;
        if (++age % 200 == 0) tries.clear();
        if (age % 40 == 0) recent.values().removeIf(v -> v < age - 40);
        if (timer > 0) {
            timer--;
            return;
        }
        World sw = schematic();
        if (sw == null) return;

        double reach = Math.min(range.get(), mc.player.getBlockInteractionRange());
        int r = (int) Math.ceil(reach);
        BlockPos base = mc.player.getBlockPos();
        Vec3d eye = mc.player.getEyePos();

        List<BlockPos> list = new ArrayList<>();
        for (BlockPos p : BlockPos.iterate(base.add(-r, -r, -r), base.add(r, r, r))) {
            if (eye.squaredDistanceTo(Vec3d.ofCenter(p)) > reach * reach) continue;
            if (wants(sw, p)) list.add(p.toImmutable());
        }
        if (list.isEmpty()) return;
        list.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(p -> eye.squaredDistanceTo(Vec3d.ofCenter(p))));
        act(list.get(0));
    }

    private void act(BlockPos p) {
        Vec3d c = Vec3d.ofCenter(p);
        float oy = mc.player.getYaw();
        float op = mc.player.getPitch();
        float ny = (float) Rotations.getYaw(c);
        float np = (float) Rotations.getPitch(c);
        mc.player.setYaw(ny);
        mc.player.setPitch(np);
        mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(ny, np, mc.player.isOnGround(), mc.player.horizontalCollision));
        try {
            if (mode.get() == Mode.Direct && direct != null) direct.invoke(null, mc);
            else Utils.rightClick();
        } catch (Throwable t) {
        }
        if (revert.get()) {
            mc.player.setYaw(oy);
            mc.player.setPitch(op);
        }
        recent.put(p, age);
        tries.merge(p, 1, Integer::sum);
        timer = delay.get();
    }

    private World schematic() {
        try {
            return (World) getWorld.invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean inLayer(BlockPos p) {
        if (!layers.get()) return true;
        try {
            Object l = getLayer.invoke(null);
            if (l == null) return true;
            if (layerCheck == null) layerCheck = l.getClass().getMethod("isPositionWithinRange", BlockPos.class);
            return (boolean) layerCheck.invoke(l, p);
        } catch (Throwable t) {
            return true;
        }
    }

    private boolean wants(World sw, BlockPos p) {
        BlockState w = sw.getBlockState(p);
        if (w.isAir() || w.getBlock().asItem() == Items.AIR) return false;
        if (w.contains(Properties.DOUBLE_BLOCK_HALF) && w.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return false;
        if (w.contains(Properties.BED_PART) && w.get(Properties.BED_PART) == BedPart.HEAD) return false;
        BlockState h = mc.world.getBlockState(p);
        boolean slabUp = w.contains(Properties.SLAB_TYPE) && w.get(Properties.SLAB_TYPE) == SlabType.DOUBLE
            && h.getBlock() == w.getBlock() && h.get(Properties.SLAB_TYPE) != SlabType.DOUBLE;
        if (!slabUp && (h.getBlock() == w.getBlock() || !h.isReplaceable())) return false;
        if (recent.getOrDefault(p, -99) > age - 6) return false;
        if (tries.getOrDefault(p, 0) >= 4) return false;
        if (!inLayer(p)) return false;
        return slabUp || mc.world.canPlace(w, p, ShapeContext.absent());
    }
}
