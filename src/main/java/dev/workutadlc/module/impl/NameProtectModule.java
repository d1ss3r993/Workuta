package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;

/**
 * Misc module: replaces your own username (and optionally friends) across HUD, nametags, and incoming chat for streaming privacy.
 */
public final class NameProtectModule extends Module {
    private final ModeSetting alias = addSetting(new ModeSetting(
            "Alias", "Streamer-safe replacement name",
            List.of("WorkutaDLCUser", "Player", "Hidden", "You"), "WorkutaDLCUser"
    ));
    private final BooleanSetting protectHud = addSetting(new BooleanSetting(
            "Protect HUD", "Mask your nickname on HUD widgets and player NameTags", true
    ));
    private final BooleanSetting protectChat = addSetting(new BooleanSetting(
            "Protect Chat", "Mask your nickname inside incoming chat messages", true
    ));
    private final BooleanSetting hideFriends = addSetting(new BooleanSetting(
            "Hide Friends", "Also mask friend nicknames as Friend", false
    ));

    public NameProtectModule() {
        super("name_protect", "NameProtect", "Hides your IGN (and optionally friends) across HUD, NameTags & chat",
                Category.MISC, Bind.NONE, false);
    }

    public static String replaceName(String text, String realName, String replacement) {
        if (text == null || text.isEmpty() || realName == null || realName.isBlank()) {
            return text;
        }
        String aliasStr = (replacement == null || replacement.isBlank()) ? "WorkutaDLCUser" : replacement;
        String lowerText = text.toLowerCase(Locale.ROOT);
        String lowerName = realName.toLowerCase(Locale.ROOT);
        int idx = lowerText.indexOf(lowerName);
        if (idx < 0) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        int pos = 0;
        int nameLen = realName.length();
        while (idx >= 0) {
            sb.append(text, pos, idx).append(aliasStr);
            pos = idx + nameLen;
            idx = lowerText.indexOf(lowerName, pos);
        }
        sb.append(text, pos, text.length());
        return sb.toString();
    }

    private String maskString(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        Minecraft mc = Minecraft.getInstance();
        String selfName = mc != null && mc.player != null ? mc.player.getName().getString()
                : (mc != null && mc.getUser() != null ? mc.getUser().getName() : "");
        String out = replaceName(text, selfName, alias.get());
        if (hideFriends.get()) {
            for (String f : FriendManager.getInstance().getFriends()) {
                out = replaceName(out, f, "Friend");
            }
        }
        return out;
    }

    public String protectHudText(String text) {
        if (!isEnabled() || !protectHud.get()) {
            return text;
        }
        return maskString(text);
    }

    public Component protectChatComponent(Component msg) {
        if (!isEnabled() || !protectChat.get() || msg == null) {
            return msg;
        }
        String raw = msg.getString();
        String masked = maskString(raw);
        if (masked.equals(raw)) {
            return msg;
        }
        MutableComponent rebuilt = Component.literal(masked);
        rebuilt.setStyle(msg.getStyle());
        return rebuilt;
    }
}
