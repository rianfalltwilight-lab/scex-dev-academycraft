package com.mohistmc.academy.client;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.gui.DataTerminalGui;
import com.mohistmc.academy.client.gui.SkillSlotGui;
import com.mohistmc.academy.client.skill.ClientSkills;
import com.mohistmc.academy.client.sound.ClientSoundUtils;
import com.mohistmc.academy.network.ToggleAbilityPacket;
import com.mohistmc.academy.network.SwitchPresetPacket;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ScrollRange;
import com.mohistmc.academy.world.AcademySounds;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public class KeyInputHandler {

    public static final KeyMapping OPEN_SKILL_SLOT = new KeyMapping(
            "key.academy.skill_slot",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            "key.categories.academy"
    );

    public static final KeyMapping TOGGLE_ABILITY = new KeyMapping(
            "key.academy.toggle_ability",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.academy"
    );

    public static final KeyMapping SKILL_1 = new KeyMapping(
            "key.academy.skill_1",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_LEFT,
            "key.categories.academy"
    );

    public static final KeyMapping SKILL_2 = new KeyMapping(
            "key.academy.skill_2",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_RIGHT,
            "key.categories.academy"
    );

    // 1.0.7 used R / F / C / Left Alt for skill 3, skill 4, preset and terminal. They clash with vanilla
    // (F swap offhand, C hotbar activator) and Iron's Spells (R wheel, Left Alt), so new installs get
    // Z / X / H / K. Existing key bindings are kept as saved; there is no migration.
    public static final KeyMapping SKILL_3 = new KeyMapping(
            "key.academy.skill_3",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Z,
            "key.categories.academy"
    );

    public static final KeyMapping SKILL_4 = new KeyMapping(
            "key.academy.skill_4",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.academy"
    );

    public static final KeyMapping SWITCH_PRESET = new KeyMapping(
            "key.academy.switch_preset",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.academy"
    );

    public static final KeyMapping OPEN_TERMINAL = new KeyMapping(
            "key.academy.open_terminal",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.academy"
    );

    private static final KeyMapping[] SKILL_KEYS = { SKILL_1, SKILL_2, SKILL_3, SKILL_4 };
    private static final SkillKeySlot[] SLOTS = new SkillKeySlot[SKILL_KEYS.length];
    static { for (int i = 0; i < SLOTS.length; i++) SLOTS[i] = new SkillKeySlot(i, SKILL_KEYS[i]); }

    private static boolean screenWasOpen;
    private static boolean toggleWasDown;
    private static long togglePressedAtMillis = -1;
    private static boolean formerDefaultMigrationChecked;

    /** Local-only teardown. Never emits packets because the connection may already be gone. */
    public static void resetClientSession() {
        for (SkillKeySlot slot : SLOTS) slot.resetSession();
        screenWasOpen = false;
        toggleWasDown = false;
        togglePressedAtMillis = -1;
        com.mohistmc.academy.client.gui.CPBarOverlay.setShowNumbers(false);
        ClientSkills.reset();
    }

    /** Client presentation state only; the server remains authoritative. */
    public static boolean isSkillHeld(int slot) {
        return slot >= 0 && slot < SLOTS.length && SLOTS[slot].held();
    }

    /** 有任何一个键位正在施法。同一时间只能有一次按住或开关类施法。 */
    static boolean isCasting() {
        for (SkillKeySlot slot : SLOTS) if (slot.busy()) return true;
        return false;
    }

    public static KeyMapping[] getSkillKeys() {
        return SKILL_KEYS;
    }

    /** Whether a mapped ability slot currently owns a vanilla mouse action. */
    public static boolean overridesMouseButton(int button) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return false;
        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (!data.isAbilityActive()) return false;
        for (int i = 0; i < SKILL_KEYS.length; i++) {
            if (SKILL_KEYS[i].matchesMouse(button)
                    && data.getCurrentPreset().getSlot(i) != null) return true;
        }
        return false;
    }

    /** Whether any mapped active ability slot shares the same physical binding as a vanilla interaction key. */
    public static boolean overridesInteractionKey(KeyMapping mapping) {
        Minecraft mc = Minecraft.getInstance();
        if (mapping == null || mc.player == null || mc.screen != null) return false;
        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (!data.isAbilityActive()) return false;
        InputConstants.Key target = mapping.getKey();
        if (target.equals(InputConstants.UNKNOWN)) return false;
        for (int i = 0; i < SKILL_KEYS.length; i++) {
            if (data.getCurrentPreset().getSlot(i) != null
                    && SKILL_KEYS[i].getKey().equals(target)) return true;
        }
        return false;
    }

    /** 收到 {@code SyncChargingStatePacket}；返回蓄力条是否应该跟着更新。 */
    public static boolean acceptChargingState(int slot, String skillId, long epoch, long generation, boolean accepted, int ticks) {
        return slot >= 0 && slot < SLOTS.length && SLOTS[slot].accept(skillId, epoch, generation, accepted, ticks);
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(OPEN_SKILL_SLOT);
        event.register(TOGGLE_ABILITY);
        event.register(SKILL_1);
        event.register(SKILL_2);
        event.register(SKILL_3);
        event.register(SKILL_4);
        event.register(SWITCH_PRESET);
        event.register(OPEN_TERMINAL);
    }

    /**
     * 处理非技能按键（终端、技能槽、切换预设及 Flashing 方向键）。
     * 同时订阅键盘与鼠标按键事件，确保绑定到鼠标中键/侧键时同样生效。
     */
    @SubscribeEvent
    public static void onKeyInput(net.neoforged.neoforge.client.event.InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            for (SkillKeySlot slot : SLOTS)
                if (slot.key.matches(event.getKey(), event.getScanCode())) slot.keyReleased();
        }
        handleAuxiliaryInput(mc, event.getAction(), key -> key.matches(event.getKey(), event.getScanCode()));
    }

    @SubscribeEvent
    public static void onMouseButton(net.neoforged.neoforge.client.event.InputEvent.MouseButton.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            for (SkillKeySlot slot : SLOTS) if (slot.key.matchesMouse(event.getButton())) slot.keyReleased();
        }
        handleAuxiliaryInput(mc, event.getAction(), key -> key.matchesMouse(event.getButton()));
    }

    private static void handleAuxiliaryInput(Minecraft mc, int action, Predicate<KeyMapping> matches) {
        if (ClientSkills.FLASHING.handleKey(mc, action, matches)) return;

        if (action == GLFW.GLFW_REPEAT) {
            // Vanilla counts every auto-repeat as a click; left queued, the next unrelated key
            // press would act on it.
            while (OPEN_TERMINAL.consumeClick()) { /* drain */ }
            while (OPEN_SKILL_SLOT.consumeClick()) { /* drain */ }
            while (SWITCH_PRESET.consumeClick()) { /* drain */ }
        }
        if (action != GLFW.GLFW_PRESS) return;

        if (OPEN_TERMINAL.consumeClick()) {
            if (com.mohistmc.academy.client.gui.FreqTransmitterGui.isTargetingWorldBlock()) {
                com.mohistmc.academy.client.gui.FreqTransmitterGui.cancelActiveSession();
                return;
            }
            if (mc.screen == null) {
                PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
                if (data.terminal().isInstalled()) {
                    mc.setScreen(new DataTerminalGui());
                } else {
                    mc.player.displayClientMessage(com.mohistmc.academy.world.item.BaseApp.terminalMessage(
                            Component.translatable("ac.terminal.notinstalled").withStyle(net.minecraft.ChatFormatting.RED)), true);
                }
            }
            return;
        }

        if (OPEN_SKILL_SLOT.consumeClick()) {
            // ClientHandler.keyEditPreset only opens PresetEditUI while the player has a category.
            if (mc.screen == null && mc.player.getData(AcademyAttachments.PLAYER_ABILITY).hasAbility()) {
                mc.setScreen(new SkillSlotGui());
            }
            return;
        }

        if (mc.screen != null) return;

        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (!data.hasAbility()) return;

        if (!data.isAbilityActive()) {
            if (SWITCH_PRESET.consumeClick()) {
                mc.player.displayClientMessage(Component.translatable("message.academy.ability.inactive")
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                return;
            }
            return;
        }

        if (SWITCH_PRESET.consumeClick()) {
            if (isCasting()) {
                ClientSoundUtils.playClient(AcademySounds.ABILITY_DENY, SoundSource.MASTER, 0.4f, 1.0f);
                return;
            }
            int next = (data.getCurrentPresetIndex() + 1) % PlayerAbilityData.PRESET_COUNT;
            PacketDistributor.sendToServer(new SwitchPresetPacket(next));
            mc.player.displayClientMessage(Component.translatable("message.academy.preset.switch_requested", next + 1)
                    .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            ClientSoundUtils.playClient(AcademySounds.ABILITY_PRESET_SWITCH, SoundSource.MASTER, 0.5f, 1.0f);
        }
    }

    /** 当前施法用滚轮选中的数值（见 {@code ChargingSkillEffect#scrollRange}）；没有就是 NaN。只用于显示。 */
    public static float scrollValue() {
        for (SkillKeySlot slot : SLOTS) if (Float.isFinite(slot.scroll())) return slot.scroll();
        return Float.NaN;
    }

    /** 施法中的技能可以占用滚轮调数值；其余按住蓄力的技能只是锁住快捷栏滚动。 */
    @SubscribeEvent
    public static void onMouseScroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || event.getScrollDeltaY() == 0) return;
        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        for (SkillKeySlot slot : SLOTS) {
            ScrollRange range = slot.scrollRange(data);
            if (range != null) slot.scrollBy((float) Math.signum(event.getScrollDeltaY()), range);
            if (range != null || slot.holding()) event.setCanceled(true);
        }
    }

    /**
     * 客户端 tick：通过 isDown() 边缘检测统一处理所有技能按键的按下/抬起。
     * 使用边缘检测替代 consumeClick()，彻底避免 GLFW_REPEAT 累积导致的
     * "技能释放后仍在蓄力" 问题。
     */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        SkillInputClientState.tick();
        migrateFormerDefaults(mc);
        boolean screenOpen = mc.screen != null || !mc.isWindowActive();
        if (screenOpen) {
            if (!screenWasOpen) for (SkillKeySlot slot : SLOTS) slot.cancelForScreen();
            screenWasOpen = true;
            for (SkillKeySlot slot : SLOTS) slot.ignoreInput();
            while (TOGGLE_ABILITY.consumeClick()) { /* drain queued clicks while UI/unfocused */ }
            toggleWasDown = TOGGLE_ABILITY.isDown();
            togglePressedAtMillis = -1;
            com.mohistmc.academy.client.gui.CPBarOverlay.setShowNumbers(false);
            return;
        }
        screenWasOpen = false;

        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        handleAbilityToggle(mc, data);

        for (SkillKeySlot slot : SLOTS) slot.tick(mc, data);
    }

    private static void handleAbilityToggle(Minecraft mc, PlayerAbilityData data) {
        boolean down = TOGGLE_ABILITY.isDown();
        if (down && !toggleWasDown) {
            while (TOGGLE_ABILITY.consumeClick()) { /* drain click bookkeeping */ }
            togglePressedAtMillis = System.currentTimeMillis();
            com.mohistmc.academy.client.gui.CPBarOverlay.setShowNumbers(true);
        } else if (!down && toggleWasDown) {
            long held = togglePressedAtMillis < 0 ? Long.MAX_VALUE
                    : System.currentTimeMillis() - togglePressedAtMillis;
            com.mohistmc.academy.client.gui.CPBarOverlay.setShowNumbers(false);
            togglePressedAtMillis = -1;
            if (held < 300 && data.hasAbility()) {
                PacketDistributor.sendToServer(ToggleAbilityPacket.INSTANCE);
                ClientSoundUtils.playClient(AcademySounds.ABILITY_PRESET_CONFIRM,
                        SoundSource.MASTER, 0.4f, 1.0f);
            }
        }
        toggleWasDown = down;
    }

    /** Migrate only the exact untouched keyboard-only tuple shipped in 0.0.10. */
    private static void migrateFormerDefaults(Minecraft mc) {
        if (formerDefaultMigrationChecked) return;
        formerDefaultMigrationChecked = true;
        boolean untouched = "key.keyboard.r".equals(SKILL_1.saveString())
                && "key.keyboard.t".equals(SKILL_2.saveString())
                && "key.keyboard.y".equals(SKILL_3.saveString())
                && "key.keyboard.u".equals(SKILL_4.saveString())
                && "key.keyboard.m".equals(TOGGLE_ABILITY.saveString())
                && "key.keyboard.b".equals(SWITCH_PRESET.saveString());
        if (!untouched) return;
        SKILL_1.setKey(InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_LEFT));
        SKILL_2.setKey(InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_RIGHT));
        SKILL_3.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_R));
        SKILL_4.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F));
        TOGGLE_ABILITY.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_V));
        SWITCH_PRESET.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_C));
        KeyMapping.resetMapping();
        mc.options.save();
    }

    /** Reconciles local input presentation when authoritative ability data changes on sync. */
    public static void reconcileWithAbilityData(PlayerAbilityData data) {
        boolean active = data != null && data.hasAbility() && data.isAbilityActive();
        for (SkillKeySlot slot : SLOTS) {
            String abandoned = slot.reconcile(data, active);
            if (abandoned != null && (!active || ChargingHudOverlay.isCharging(abandoned)))
                ChargingHudOverlay.resetClientSession();
        }
        if (!active || !data.hasLearnedSkill(ClientSkills.FLASHING.id)) ClientSkills.FLASHING.setActive(false);
    }
}
