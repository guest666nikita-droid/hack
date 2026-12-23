package com.test.actester;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.Tags;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod("actester")
@Mod.EventBusSubscriber(modid = "actester", value = Dist.CLIENT)
public class ACTester {

    // ВПИШИ АДРЕС СВОЕГО СЕРВЕРА (точно как в списке серверов)
    private static final String MY_SERVER = "127.0.0.1:25565";

    // Настройки тестов
    private static final double SPEED = 0.6;   // блоков за тик (бег ~0.28)
    private static final double REACH = 4.5;   // ванилла в выживании ~3.0

    private static final KeyMapping FLY = key("Fly", GLFW.GLFW_KEY_G);
    private static final KeyMapping SPD = key("Speed", GLFW.GLFW_KEY_V);
    private static final KeyMapping AURA = key("KillAura", GLFW.GLFW_KEY_K);
    private static final KeyMapping NOFALL = key("NoFall", GLFW.GLFW_KEY_N);

    private static boolean fly, speed, aura, nofall;

    private static final KeyMapping XRAY = key("XRay", GLFW.GLFW_KEY_X);
    private static final KeyMapping ANTIKB = key("AntiKnockback", GLFW.GLFW_KEY_J);
    private static final KeyMapping GHOST = key("GhostBlock", GLFW.GLFW_KEY_B);
    private static final KeyMapping AIM = key("Aim", GLFW.GLFW_KEY_R);

    private static boolean xray, antikb, aim;
    private static final List<BlockPos> ores = new ArrayList<>();
    private static int scanTimer;
    private static boolean wasFly;
    private static final KeyMapping MENU = key("Menu", GLFW.GLFW_KEY_RIGHT_SHIFT);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, InputConstants.Type.KEYSYM, code, "AC Tester");
    }

    private static boolean allowed(Minecraft mc) {
        if (mc.hasSingleplayerServer()) return true;
        ServerData server = mc.getCurrentServer();
        return server != null && server.ip.equalsIgnoreCase(MY_SERVER);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (e.phase == TickEvent.Phase.START) {
            // гасим отбрасывание до того, как игрок сдвинется
            if (antikb && p != null && p.hurtTime > 0 && allowed(mc)) {
                p.setDeltaMovement(0, Math.min(p.getDeltaMovement().y, 0), 0);
            }
            return;
        }
        if (p == null || mc.level == null || !allowed(mc)) {
            fly = speed = aura = nofall = false;
            xray = antikb = aim = false;
            ores.clear();
            return;
        }

        while (FLY.consumeClick()) {
            fly = !fly;
            msg(p, "Fly", fly);
        }
        while (MENU.consumeClick()) mc.setScreen(new Menu());

        if (wasFly && !fly) {
            p.getAbilities().flying = p.isSpectator();
            p.getAbilities().mayfly = p.isCreative() || p.isSpectator();
            p.onUpdateAbilities();
        }
        wasFly = fly;
        while (SPD.consumeClick()) msg(p, "Speed", speed = !speed);
        while (AURA.consumeClick()) msg(p, "KillAura", aura = !aura);
        while (NOFALL.consumeClick()) msg(p, "NoFall", nofall = !nofall);

        while (XRAY.consumeClick()) {
            msg(p, "XRay", xray = !xray);
            scanTimer = 0;
        }
        while (ANTIKB.consumeClick()) msg(p, "AntiKnockback", antikb = !antikb);
        while (AIM.consumeClick()) msg(p, "Aim", aim = !aim);

        // призрачный блок под ногами: есть только у клиента
        while (GHOST.consumeClick()) {
            BlockPos pos = BlockPos.containing(p.getX(), p.getY() - 0.5, p.getZ());
            if (mc.level.getBlockState(pos).canBeReplaced()) {
                mc.level.setBlock(pos, Blocks.GLASS.defaultBlockState(), 3);
            }
        }

        // поиск руды раз в секунду
        if (xray && --scanTimer <= 0) {
            scanTimer = 20;
            ores.clear();
            BlockPos c = p.blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(c.offset(-16, -16, -16), c.offset(16, 16, 16))) {
                var state = mc.level.getBlockState(pos);
                if (state.is(Tags.Blocks.ORES) || state.is(Blocks.ANCIENT_DEBRIS)) ores.add(pos.immutable());
            }
        }

        if (aim) aimAtNearest(mc, p);

        if (fly && !p.getAbilities().flying) {
            p.getAbilities().mayfly = true;
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
        }

        if (speed) {
            float f = p.input.forwardImpulse;
            float s = p.input.leftImpulse;
            if (f != 0 || s != 0) {
                double yaw = Math.toRadians(p.getYRot());
                Vec3 dir = new Vec3(s * Math.cos(yaw) - f * Math.sin(yaw), 0,
                        f * Math.cos(yaw) + s * Math.sin(yaw)).normalize().scale(SPEED);
                p.setDeltaMovement(dir.x, p.getDeltaMovement().y, dir.z);
            }
        }

        if (nofall && p.fallDistance > 2.0F) {
            p.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true));
        }

        if (aura && mc.gameMode != null && p.getAttackStrengthScale(0) >= 1.0F) {
            for (LivingEntity t : mc.level.getEntitiesOfClass(LivingEntity.class,
                    p.getBoundingBox().inflate(REACH))) {
                if (t == p || !t.isAlive() || t instanceof ArmorStand) continue;
                if (p.distanceTo(t) > REACH) continue;
                mc.gameMode.attack(p, t);
                p.swing(InteractionHand.MAIN_HAND);
                break;
            }
        }
    }

    private static void aimAtNearest(Minecraft mc, LocalPlayer p) {
        LivingEntity best = null;
        double bestDist = 6.0;
        for (LivingEntity t : mc.level.getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(6.0))) {
            if (t == p || !t.isAlive() || t instanceof ArmorStand || !p.hasLineOfSight(t)) continue;
            double d = p.distanceTo(t);
            if (d < bestDist) {
                best = t;
                bestDist = d;
            }
        }
        if (best == null) return;
        Vec3 v = best.getEyePosition().subtract(p.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(v.z, v.x)) - 90F;
        float pitch = (float) -Math.toDegrees(Math.atan2(v.y, v.horizontalDistance()));
        // 0.4 = плавность, 1.0 = мгновенная наводка
        p.setYRot(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()) * 0.4F);
        p.setXRot(p.getXRot() + (pitch - p.getXRot()) * 0.4F);
    }

    // цвет подсветки для каждой руды (RRGGBB)
    private static int color(net.minecraft.world.level.block.state.BlockState s) {
        if (s.is(net.minecraft.tags.BlockTags.COAL_ORES)) return 0x000000;     // уголь: чёрный
        if (s.is(net.minecraft.tags.BlockTags.IRON_ORES)) return 0x8B4513;     // железо: коричневый
        if (s.is(net.minecraft.tags.BlockTags.GOLD_ORES)) return 0xFFFF00;     // золото: жёлтый
        if (s.is(net.minecraft.tags.BlockTags.COPPER_ORES)) return 0xFF8000;   // медь: оранжевый
        if (s.is(net.minecraft.tags.BlockTags.REDSTONE_ORES)) return 0xFF0000; // редстоун: красный
        if (s.is(net.minecraft.tags.BlockTags.LAPIS_ORES)) return 0x0000FF;    // лазурит: синий
        if (s.is(net.minecraft.tags.BlockTags.DIAMOND_ORES)) return 0x00FFFF;  // алмаз: голубой
        if (s.is(net.minecraft.tags.BlockTags.EMERALD_ORES)) return 0x00FF00;  // изумруд: зелёный
        if (s.is(Blocks.NETHER_QUARTZ_ORE)) return 0xFFFFFF;                   // кварц: белый
        if (s.is(Blocks.ANCIENT_DEBRIS)) return 0xFF00FF;                      // обломки: розовый
        return 0x808080;                                                       // другие: серый
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (!xray || ores.isEmpty()
                || e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        for (BlockPos pos : ores) {
            int c = color(Minecraft.getInstance().level.getBlockState(pos));
            LevelRenderer.renderLineBox(pose, buf, new AABB(pos),
                    (c >> 16 & 255) / 255F, (c >> 8 & 255) / 255F, (c & 255) / 255F, 1F);
        }
        Tesselator.getInstance().end();
        RenderSystem.enableDepthTest();
        pose.popPose();
    }

    private static void msg(LocalPlayer p, String name, boolean on) {
        p.displayClientMessage(Component.literal(name + (on ? ": ON" : ": OFF")), true);
    }

    private static class Menu extends Screen {
        Menu() {
            super(Component.literal("AC Tester"));
        }

        @Override
        protected void init() {
            toggle(0, "Fly", () -> fly, () -> fly = !fly);
            toggle(1, "Speed", () -> speed, () -> speed = !speed);
            toggle(2, "KillAura", () -> aura, () -> aura = !aura);
            toggle(3, "NoFall", () -> nofall, () -> nofall = !nofall);
            toggle(4, "XRay", () -> xray, () -> xray = !xray);
            toggle(5, "AntiKnockback", () -> antikb, () -> antikb = !antikb);
            toggle(6, "Aim", () -> aim, () -> aim = !aim);
        }

        private void toggle(int i, String name, java.util.function.BooleanSupplier state, Runnable flip) {
            addRenderableWidget(Button.builder(label(name, state.getAsBoolean()), b -> {
                flip.run();
                b.setMessage(label(name, state.getAsBoolean()));
            }).bounds(width / 2 - 75, 40 + i * 22, 150, 20).build());
        }

        private static Component label(String name, boolean on) {
            return Component.literal(name + (on ? ": ON" : ": OFF"));
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
            renderBackground(g);
            g.drawCenteredString(font, title, width / 2, 20, 0xFFFFFF);
            super.render(g, mouseX, mouseY, partial);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    @Mod.EventBusSubscriber(modid = "actester", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent e) {
            e.register(FLY);
            e.register(SPD);
            e.register(AURA);
            e.register(NOFALL);
            e.register(XRAY);
            e.register(ANTIKB);
            e.register(GHOST);
            e.register(AIM);
            e.register(MENU);
        }
    }
}
