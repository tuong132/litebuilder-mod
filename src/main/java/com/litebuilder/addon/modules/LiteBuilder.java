package com.litebuilder.addon.modules;

import com.litebuilder.addon.LiteBuilderAddon;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.*;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Set;

/** Tự đặt khối theo bản vẽ Litematica; hết vật liệu thì mở rương gần đó lấy. */
public class LiteBuilder extends Module {
    private enum State { SCAN, WAIT_CHEST }

    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Double> range = sg.add(new DoubleSetting.Builder()
        .name("range").description("Tầm với để đặt khối và mở rương.")
        .defaultValue(4.5).range(1, 6).sliderRange(1, 6).build());

    private final Setting<Integer> placeDelay = sg.add(new IntSetting.Builder()
        .name("place-delay").description("Số tick chờ giữa hai lần đặt khối.")
        .defaultValue(2).range(0, 20).sliderRange(0, 20).build());

    private final Setting<Integer> chestDelay = sg.add(new IntSetting.Builder()
        .name("chest-delay").description("Số tick chờ sau mỗi lần ghé rương.")
        .defaultValue(5).range(0, 40).sliderRange(0, 40).build());

    private State state = State.SCAN;
    private int cooldown, timeout;
    private Item needed;
    private BlockPos currentChest;
    private final Set<BlockPos> emptyChests = new HashSet<>();
    private boolean warnedOut;

    public LiteBuilder() {
        super(LiteBuilderAddon.CATEGORY, "lite-builder",
            "Đặt khối theo bản vẽ Litematica và lấy vật liệu từ rương gần đó.");
    }

    @Override
    public void onActivate() { reset(); }

    @Override
    public void onDeactivate() { reset(); }

    private void reset() {
        state = State.SCAN; cooldown = 0; timeout = 0; needed = null; currentChest = null;
        emptyChests.clear(); warnedOut = false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;
        if (cooldown > 0) { cooldown--; return; }
        ClientPlayerEntity p = mc.player;

        if (state == State.WAIT_CHEST) { handleChestScreen(p); return; }
        if (mc.currentScreen != null) return;

        WorldSchematic schem = SchematicWorldHandler.getSchematicWorld();
        if (schem == null) return; // chưa nạp bản vẽ

        double reach = range.get();
        int radius = (int) Math.ceil(reach);
        BlockPos origin = p.getBlockPos();
        BlockPos best = null;
        BlockState bestTarget = null;

        outer:
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos pos = origin.add(dx, dy, dz);
                    if (p.getEyePos().distanceTo(Vec3d.ofCenter(pos)) > reach) continue;
                    BlockState target = schem.getBlockState(pos);
                    if (target.isAir() || !target.getFluidState().isEmpty()) continue;
                    BlockState cur = mc.world.getBlockState(pos);
                    if (!(cur.isAir() || cur.isReplaceable())) continue;
                    if (target.getBlock().asItem() == Items.AIR) continue;
                    if (!target.getCollisionShape(mc.world, pos).isEmpty()
                        && p.getBoundingBox().intersects(new Box(pos))) continue;
                    if (findSupport(pos) == null) continue;
                    best = pos; bestTarget = target;
                    break outer;
                }
            }
        }
        if (best == null) return;

        Item item = bestTarget.getBlock().asItem();
        int hotbar = ensureInHotbar(p, item);
        if (hotbar >= 0) {
            warnedOut = false;
            p.getInventory().setSelectedSlot(hotbar);
            BlockHitResult hit = findSupport(best);
            if (hit != null) {
                mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit);
                p.swingHand(Hand.MAIN_HAND);
            }
            cooldown = placeDelay.get();
        } else {
            needed = item;
            if (!openNearestChest(p)) {
                if (!warnedOut) {
                    warning("Hết %s và không còn rương nào trong tầm với.", item.getName().getString());
                    warnedOut = true;
                }
                cooldown = 40;
            }
        }
    }

    private BlockHitResult findSupport(BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.offset(d);
            BlockState ns = mc.world.getBlockState(n);
            if (ns.isAir() || ns.isReplaceable() || !ns.getFluidState().isEmpty()) continue;
            if (ns.hasBlockEntity()) continue; // tránh vô tình mở rương/lò
            Direction face = d.getOpposite();
            Vec3d hit = Vec3d.ofCenter(n).add(Vec3d.of(face.getVector()).multiply(0.5));
            return new BlockHitResult(hit, face, n, false);
        }
        return null;
    }

    private int ensureInHotbar(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++)
            if (p.getInventory().getStack(i).isOf(item)) return i;
        for (int i = 9; i < 36; i++) {
            if (p.getInventory().getStack(i).isOf(item)) {
                int hb = p.getInventory().getSelectedSlot();
                mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, i, hb, SlotActionType.SWAP, p);
                return hb;
            }
        }
        return -1;
    }

    private boolean openNearestChest(ClientPlayerEntity p) {
        double reach = range.get();
        BlockPos base = p.getBlockPos();
        int r = (int) Math.ceil(reach) + 1;
        BlockPos best = null; double bestDist = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
            BlockPos pos = base.add(dx, dy, dz);
            if (emptyChests.contains(pos)) continue;
            Block b = mc.world.getBlockState(pos).getBlock();
            if (!(b instanceof ChestBlock || b instanceof BarrelBlock)) continue;
            double d = p.getEyePos().distanceTo(Vec3d.ofCenter(pos));
            if (d <= reach && d < bestDist) { best = pos; bestDist = d; }
        }
        if (best == null) return false;

        currentChest = best;
        mc.interactionManager.interactBlock(p, Hand.MAIN_HAND,
            new BlockHitResult(Vec3d.ofCenter(best), Direction.UP, best, false));
        state = State.WAIT_CHEST;
        timeout = 40;
        return true;
    }

    private void handleChestScreen(ClientPlayerEntity p) {
        if (!(mc.currentScreen instanceof GenericContainerScreen screen)) {
            if (--timeout <= 0) { emptyChests.add(currentChest); state = State.SCAN; }
            return;
        }
        GenericContainerScreenHandler h = screen.getScreenHandler();
        int chestSlots = h.getRows() * 9;
        boolean took = false;
        for (int i = 0; i < chestSlots; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.isOf(needed)) {
                mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, p);
                took = true;
                break;
            }
        }
        if (!took) emptyChests.add(currentChest);
        p.closeHandledScreen();
        state = State.SCAN;
        cooldown = chestDelay.get();
    }
}
